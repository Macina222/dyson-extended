# Aplikacja Android — plan kolejnych funkcji

Stan na 2 grudnia 2026. Każdy krok jest mały: po każdym da się uruchomić aplikację (▶ Run) i zobaczyć efekt.
Zasada danych („podejście C”): proste statystyki liczy Kotlin z lokalnej historii (`HistoryStore`),
złożone rzeczy z dashboardu przenosimy dopiero, gdy są naprawdę potrzebne.

## Co już jest

| Zakładka / element | Zawartość |
|---|---|
| **Now** | Karta jakości powietrza (buźka + ikona dominującego czynnika), temperatura i wilgotność z paskiem komfortu, 5 czujników z wykresem z 6 h. Szkielet podczas ładowania, dane trzymane między zakładkami. |
| **State** | 7 ustawień oczyszczacza + przewidywania filtra, zbiornika i głębokiego czyszczenia (zgodne z dashboardem, `Predictions.kt`). |
| **Charts** | Pełna historia z lokalnej kopii, zakresy 6 h – 7 dni, odczyt po dotknięciu, min/średnia/P95/max. |
| **Reports** | Pusta. |
| **Settings** (⚙ w prawym górnym rogu) | Pusta strona. |

## Krok 0 — porządki (przed nowymi funkcjami)

- [ ] **Commit** obecnych zmian (zakładka State, przewidywania, czcionka, ⚙, `api.py`, `app.py`).
- [ ] Sprawdzić na telefonie, czy pierwsze pobranie historii w nowym formacie (`readings_v2.csv`) przeszło i karty Maintenance pokazują te same liczby co dashboard.

## Etap 1 — Settings (fundament dla reszty)

Teraz progi, objętość pokoju i adres collectora są wpisane na sztywno w kodzie. Kolejne zakładki będą z nich korzystać, więc Settings idą pierwsze.

1. **Zapisywanie ustawień** w telefonie (Jetpack DataStore): mała klasa `AppSettings` z wartościami domyślnymi z dashboardu (`DEFAULT_SETTINGS` w `app.py`).
2. **Objętość pokoju** (45 m³) → używana przez kartę *Air changes* w State.
3. **Progi alarmowe** PM2.5 15 · PM10 45 · VOC 4 · NO₂ 4 · HCHO 0.100 → linie na wykresach w Charts i godziny powyżej progu.
4. **Zakresy komfortu**: temperatura 19–24 °C, pasmo wilgotności.
5. **Adres collectora** (dziś `COLLECTOR_URL` w `DysonApi.kt`) + przycisk „Test connection”.
6. **Informacje o collectorze**: bateria telefonu-collectora (`/api/now` → `collector`), wiek ostatniego odczytu, liczba wierszy w lokalnej kopii, przycisk „Re-download history”.

Do decyzji: czy ustawienia mają być wspólne z dashboardem (wysyłane na collector jak notatki), czy osobne dla telefonu. Na start: osobne.

## Etap 2 — Reports: raport tygodniowy

Odpowiednik zakładki *Weekly Report* z dashboardu, liczony w Kotlinie z `HistoryStore`. Wizualnie, nie tabelami.

1. Wybór tygodnia (ten / poprzedni) jako przyciski Expressive.
2. **„Typowe poziomy vs limity”**: dla każdego czujnika pasek mediana–P95 na tle progu.
3. **Godziny powyżej progu dziennie**: słupki na 7 dni.
4. **Dzienne P95 vs mediana** dla wybranego czujnika.
5. Krótkie podsumowanie tygodnia: % czasu z dobrą jakością, zmiana względem poprzedniego tygodnia (strzałka ↑↓).

## Etap 3 — Reports: raport miesięczny

1. **Kalendarz PM2.5**: siatka dni miesiąca pokolorowana wg jakości (heatmapa).
2. **Rytm dnia**: heatmapa godzina × dzień tygodnia.
3. Najgorsze epizody miesiąca (top 3) z czasem powrotu do normy.

## Etap 4 — Powietrze na zewnątrz

Aplikacja pobiera dane sama, bez collectora (jak dashboard).

1. **Odczyt GIOŚ** z najbliższej stacji (PM2.5/PM10 teraz) → mała karta „Outside” na Now.
2. **Prognoza Open-Meteo na 12 h**: najlepsze okno do wietrzenia, ostrzeżenia o burzy, wietrze i smogu (port `build_outdoor_outlook`, te same stałe co `notify.py`).
3. Na wykresie PM2.5 w Charts: przełącznik „pokaż zewnątrz”.

## Etap 5 — Zdarzenia i notatki

1. **Oś zdarzeń**: wykryte skoki (port `detect_spikes` / `detect_timeline_events`) jako lista z ikonami pod wykresem w Charts.
2. **Dodawanie notatek z telefonu** („Gotowanie”, „Dolałem wody”, …). Wymaga zapisu na collectorze (`POST /api/events`) i drogi do dashboardu. Syncthing działa tylko telefon → komputer, więc collector mógłby zapisywać notatki w `DysonData/` obok `env.csv`. Do przemyślenia przed startem.

## Etap 6 — Dodatki

- **Widżet na ekran główny**: buźka + PM2.5 + stan zbiornika (Jetpack Glance).
- **Nagłówek z werdyktem** jak w dashboardzie (`build_verdict`): jedno zdanie „co teraz najważniejsze” nad zakładkami.
- **Działanie offline po restarcie**: zapamiętanie ostatniego `/api/now` na dysku, żeby po uruchomieniu nie było szkieletu.
- **AI Briefing** (OpenRouter) — na sam koniec, opcjonalnie.

## Świadomie pominięte

- Małe wykresy w kartach Maintenance (filtr 90 dni, poziom wody) — za dużo jak na telefon.
- Powiadomienia push — już działają przez ntfy z collectora (`notify.py`); aplikacja nie musi tego dublować.

## Pamiętać przy zmianach

- Logika skopiowana z `app.py` (przewidywania, progi, skale, prognozy) musi zostać zgodna — lista w `CLAUDE.md`, sekcja „Duplicated logic to keep in sync”.
- Nowe kolumny w `/api/rows` (`SYNC_COLUMNS` w `api.py`) → `HistoryStore.rowToReading` + nowa wersja pliku (`readings_v3.csv`).
- Po zmianie `collector/*.py` → `./deploy.sh`.
