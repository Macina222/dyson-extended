# Aplikacja Android — plan kolejnych funkcji

Stan na 2 grudnia 2026 (wieczór). Każdy krok jest mały: po każdym da się uruchomić aplikację (▶ Run) i zobaczyć efekt.
Zasada danych („podejście C”): proste statystyki liczy Kotlin z lokalnej historii (`HistoryStore`),
złożone rzeczy z dashboardu przenosimy dopiero, gdy są naprawdę potrzebne.

## Co już jest

| Zakładka / element | Zawartość |
|---|---|
| **Now** | Karta jakości powietrza (buźka + ikona dominującego czynnika + wykres „Severity · 6 h”), Quick tiles (0–3 kafelki wybrane przez użytkownika), temperatura i wilgotność z paskiem komfortu, 5 czujników z wykresem z 6 h. Szkielet podczas ładowania, dane trzymane między zakładkami. |
| **Outside** ☁ | Ikona w pigułce = pogoda teraz (chmurka, zanim przyjdzie prognoza). Domek vs kształt pogody w kolorach IJP, 12 h prognozy z oknem wietrzenia, porady (burza, wiatr, deszcz, smog). Lokalizacja mieszkania w Settings. |
| **State** | 7 ustawień oczyszczacza + przewidywania filtra, zbiornika i głębokiego czyszczenia (zgodne z dashboardem, `Predictions.kt`). |
| **Charts** | Pełna historia z lokalnej kopii, zakresy 6 h – 7 dni, odczyt po dotknięciu, min/średnia/P95/max, skoki z podejrzaną przyczyną. |
| **Reports** | Raport dzienny (Day): wynik dnia, takeaways, KPI, wykresy kołowe, pasek doby, porównanie z poprzednim dniem. Raport tygodniowy (Week). Raport miesięczny (Month): kalendarz, rytm dnia, IJP, epizody. |
| **Settings** (⚙ w prawym górnym rogu) | Gotowe (etap 1). |

## Etap 1 — Settings ✅ (2 grudnia 2026)

Zrobione: General (motyw, domyślny zakres Charts), objętość pokoju, zakresy komfortu, progi alarmowe,
reset do domyślnych, Advanced (collector: adres + test, bateria, ponowne pobranie historii; Diagnose setup).
Ustawienia telefonu są osobne od dashboardu.

## Etap 2 — Reports: dzienny, tygodniowy, miesięczny

Wszystko liczone w Kotlinie z `HistoryStore`, granice dni w strefie Europe/Warsaw. Wykresy zamiast tabel.

### Wspólna góra zakładki

```
┌──────────────────────────────────────┐
│ Reports                           ⚙  │
│ [  Day  |  Week  |  Month  ]         │  ← SegmentedChoice
│   ‹   Today, 2 Dec (so far)   ›      │  ← strzałki: poprzedni / następny okres
└──────────────────────────────────────┘
```

Każde porównanie wygląda tak samo: pigułka „▲ 3.2 vs yesterday”, zielona = lepiej, czerwona = gorzej,
szara = obojętnie (np. temperatura). Dla trwającego okresu („Today so far”) porównanie jest z tymi samymi
godzinami poprzedniego dnia, żeby nie porównywać 14 h z pełną dobą.

### Raport dzienny ✅ (2 grudnia 2026; porównanie „today so far” z tymi samymi godzinami wczoraj — decyzja użytkownika)

```
┌──────────────────────────────────────┐
│ ◯ 96%   Good air       😄            │  1. Karta wyniku dnia: falisty pierścień = % czasu
│ ring    ▲ +3 pp vs yesterday         │     w Good, buźka, pigułka porównania
├──────────────────────────────────────┤
│ ✦ Instant takeaways                  │  2. 3–5 punktów z ikonami:
│ (✓) Good for 96% of the day          │     • % czasu Good
│ (!) Peak PM2.5 41 µg/m³ at 18:20     │     • najwyższy odczyt (czynnik, wartość, godzina)
│ (☾) Cleanest hour 2 µg/m³ ~04:00     │     • najczystsza godzina PM2.5
│ (💧) Misted 22% (~5 h)               │     • nawilżanie (% i godziny)
│ (⚠) 1 h 10 min above PM2.5 limit     │     • czas powyżej progu z Settings
├──────────────────────────────────────┤
│ [Avg PM2.5 ▼]   [Avg VOC ▲]          │  3. Siatka 2×2 KPI z pigułkami porównania:
│ [Climate   – ]  [Mist duty ▲]        │     PM2.5, VOC, temp·wilgotność, nawilżanie
├──────────────────────────────────────┤
│  ◔ Time in tier    ◕ Dominant        │  4. Dwa wykresy kołowe obok siebie:
│  Good 96% (+3)     PM2.5 61%         │     • czas w progach Dysona (Good/Moderate/…)
│  Moderate 4% (−3)  VOC 30% …         │     • który czynnik dominował (dashboard: „Dominant
│                                      │       pollution”); legenda z porównaniem do wczoraj
├──────────────────────────────────────┤
│ ◔ ◔ ◔ ◔ ◔  PM2.5 PM10 VOC NO₂ HCHO   │  5. Pięć małych pierścieni — udział Good dla
│                                      │     każdego czujnika („Air quality breakdown”)
├──────────────────────────────────────┤
│ 00 ▇▇▇▇▇▇▇▇▇▇▇▇▇▇▇▆▅▇▇▇▇▇▇▇ 24       │  6. Pasek doby: 24 kafelki godzin w kolorze
│                                      │     progu — od razu widać, kiedy było źle
└──────────────────────────────────────┘
```

### Raport tygodniowy ✅ (2 grudnia 2026; pon–niedz, trwający tydzień vs ten sam odcinek poprzedniego)

1. Karta wyniku tygodnia: % Good + porównanie z poprzednim tygodniem.
2. Instant takeaways tygodnia: najlepszy i najgorszy dzień, suma godzin powyżej progów, trend.
3. **% Good dzień po dniu**: 7 słupków w kolorach, wczorajszy tydzień jako cień w tle.
4. **„Typowe poziomy vs limity”**: dla każdego czujnika pasek mediana–P95 na tle progu.
5. **Godziny powyżej progu dziennie**: słupki skumulowane per czujnik.
6. Wykres kołowy: dominujący czynnik w tygodniu.

### Raport miesięczny ✅ (2 grudnia 2026; trwający miesiąc vs te same dni poprzedniego)

1. Karta wyniku miesiąca + porównanie z poprzednim miesiącem.
2. **Kalendarz PM2.5**: siatka dni w kolorach progów (dotknięcie dnia otwiera jego raport dzienny).
3. **Rytm dnia**: heatmapa godzina × dzień tygodnia.
4. **Indeks IJP (0–6)**: wykres kołowy udziału klas (jak w dashboardzie).
5. Top 3 epizody zanieczyszczeń z czasem powrotu do normy.

### Kolejność budowy

1. Góra zakładki + karta wyniku dnia + porównanie (fundament: liczenie okresów i delty).
2. Instant takeaways + KPI 2×2.
3. Komponent wykresu kołowego (Canvas, animowany) → dwa koła + pięć małych pierścieni.
4. Pasek doby.
5. Raport tygodniowy (używa tych samych klocków).
6. Raport miesięczny.

## Etap 3 — Powietrze na zewnątrz ✅ (2 grudnia 2026: zakładka ★ Tips „Recommendations”, projekt w docs/superpowers/specs/2026-12-02-tips-tab-design.md)

Aplikacja pobiera dane sama, bez collectora (jak dashboard).

1. **Odczyt GIOŚ** z najbliższej stacji (PM2.5/PM10 teraz) → mała karta „Outside” na Now.
2. **Prognoza Open-Meteo na 12 h**: najlepsze okno do wietrzenia, ostrzeżenia o burzy, wietrze i smogu (port `build_outdoor_outlook`, te same stałe co `notify.py`).
3. Na wykresie PM2.5 w Charts: przełącznik „pokaż zewnątrz”.

## Poprawki po testach znajomych ✅ (2 grudnia 2026, noc)

- Rytm dnia (raport miesięczny): wszystkie czujniki — PM2.5, PM10, VOC, NO₂, HCHO + wilgotność i nawilżanie (skale jak w dashboardzie).
- Każda karta ma nagłówek z ikoną i pogrubionym tytułem (`CardHeader.kt`); grubsze tytuły też w Now, State, Tips, Charts i Settings.
- Dotknięcie daty w Reports otwiera kalendarz (Day: ten dzień, Week/Month: tydzień/miesiąc z wybranym dniem); tylko dni od pierwszego odczytu do dziś.
- Settings podzielone na dwie strony: **Settings | About** (About: aplikacja, skąd dane, z czego zbudowana).

## Etap 3½ — Nawigacja gestami

1. ✅ **Predictive back** (3 grudnia 2026): `android:enableOnBackInvokedCallback` w manifeście; Settings leży nad zakładkami i przy geście „wstecz” kurczy się za palcem (`PredictiveBackHandler` + `Modifier.predictiveBack` w `MainActivity.kt`); „wstecz” na innej zakładce wraca do Now, dopiero z Now wychodzi z aplikacji.
2. ✅ **Przesuwanie między zakładkami** (3 grudnia 2026): `HorizontalPager` w `MainTabs` jest jedynym źródłem informacji o otwartej zakładce; pigułka przełącza się w połowie przesunięcia; kliknięcie dalekiej zakładki przeskakuje strony pośrednie (`slideTo`). Wykres w Charts zachowuje przeciąganie do odczytu; rzędy chipów najpierw przewijają się do końca, potem przesuwa się zakładka.

## Poprawki 3 grudnia 2026 ✅

- Zakładka **Tips → Outside**: ikona pokazuje aktualną pogodę z pierwszej godziny prognozy (księżyc przy bezchmurnej nocy — `is_day` z Open-Meteo); domyślnie chmurka. Tytuł ekranu „Outside”.
- Raport miesięczny, karta **Pollution episodes & recovery**: po lewej wykres kołowy — ile skoków było na każdym czujniku (PM2.5/PM10/VOC, jak `detect_spikes`), po prawej czas powrotu pod limit po szczycie: średni, najszybszy, najwolniejszy (tylko zakończone epizody). Pod spodem zwinięta lista 3 najgorszych epizodów.

- Reports: karty **Time in tier** i **Polish air quality index** połączone w jedną „Time in air quality class” z przełącznikiem **Dyson | IJP** (we wszystkich raportach, wybór wspólny dla Day/Week/Month); IJP liczone teraz dla każdego okresu (`DayStats.ijpShares` / `meanIjp`), z porównaniem do poprzedniego okresu. Karta klas i „Main pollutant” na całą szerokość, jedna pod drugą.
- Settings: „Reset to defaults” (bez „dashboard”); pod progami alarmowymi tabelka zalecanych limitów WHO / Dyson (te same liczby co domyślne progi, ✎ przy zmienionych); przełącznik „I don't know my room's volume” chowa kartę „Air changes” w State (samotna ostatnia karta w siatce State zajmuje całą szerokość).

## Etap 3¾ — Quick Tiles na Now ✅ (3 grudnia 2026)

Zrobione wg `docs/superpowers/specs/2026-12-03-quick-tiles-design.md`: sekcja „Quick tiles” z ołówkiem ✎ pod kartą
Air quality; domyślnie brak kafelków, tylko przerywana ramka „Press ✎ to customize your Quick Tiles”. Ołówek, ramka
i przycisk „Edit Quick Tiles” w Settings → General otwierają ten sam edytor (pełny ekran, gest „wstecz” jak w Settings):
podgląd na żywo, max 3, kolejność strzałkami ↑↓ (bez przeciągania). Przełącznik „Show Quick Tiles on Now” chowa całą
sekcję. Kafelek „Above limits today” pokazuje najgorszy pojedynczy czujnik (bez sumowania nakładających się minut).
Dotknięcie kafelka tylko przełącza zakładkę; bateria otwiera Settings. Logika w `data/QuickTiles.kt` (testy `QuickTilesTest`).

Pierwotny plan:

Rząd 1–3 małych kafelków pod kartą Air quality: szybka informacja bez wchodzenia głębiej.
Użytkownik wybiera, które (max 3); kafelki dzielą szerokość po równo (1 = cała szerokość, 2 = połówki, 3 = trzecie).
Każdy kafelek: ikona + duża wartość + krótki podpis; dotknięcie przenosi tam, gdzie są szczegóły.

Kandydaci (wszystko z danych, które aplikacja już ma):

| Kafelek | Wartość | Źródło | Dotknięcie → |
|---|---|---|---|
| 💧 Zbiornik | „~6 h” do pustego / „Empty” | `predict_water_tank` (Predictions.kt) | State → Maintenance |
| 🧽 Filtr | „9 %” · wymiana ~24 gru | `predict_filter_life` | State → Maintenance |
| ✨ Głębokie czyszczenie | „za 3 dni” / „Due” | `predict_deep_clean` | State → Maintenance |
| ☁ Na zewnątrz | PM2.5 53 · −6 °C, kolor IJP | GIOŚ + Open-Meteo (TipsModel) | Outside |
| 🪟 Wietrzenie | „10:00–13:00” / „Not today” | `build_outdoor_outlook` | Outside |
| ✅ Dziś | „86 % Good” | DailyReport (dziś) | Reports → Day |
| ⏱ Powyżej limitów dziś | „1 h 46 min” | DailyReport.minutesAbove | Reports → Day |
| 🌀 Wentylator | „AUTO · Night” / „5” | /api/now | State |
| 🌫 Nawilżanie | „ON · cel 50 %” / „Misting” | /api/now | State |
| 🔋 Bateria collectora | „78 % ⚡” (ostrzeżenie < 20 %) | /api/now `collector` | Settings → Advanced |

Domyślnie (propozycja, zmieniona: domyślnie brak kafelków): Zbiornik · Na zewnątrz · Filtr.
Wybór w Settings → General („Quick tiles on Now”: lista z przełącznikami, max 3, kolejność przeciąganiem)
albo długie przytrzymanie kafelka na Now → arkusz z wyborem. Kafelek w stanie alarmu (pusty zbiornik,
filtr < 10 %, bateria < 20 %) dostaje kolor ostrzeżenia, żeby było widać bez czytania.

## Etap 4 — Zdarzenia i notatki

1. ✅ **4a: Skoki z podejrzaną przyczyną** (3 grudnia 2026, projekt `docs/superpowers/specs/2026-12-03-spike-causes-design.md`):
   karta „Spikes · 24 h” w Charts pod statystykami. Skoki (próg z Settings, wszystkie 5 czujników) nakładające się
   w czasie łączone w jedno zdarzenie; przyczyna: notatka z dashboardu („You noted: …”) → gotowanie → sprzątanie →
   okno → spray/chemia (tylko VOC) → „Unknown cause”. Czynności wykrywane jak w dashboardzie (`data/Activities.kt`).
   Czerwone kropki na wykresie = szczyty; dotknięcie wiersza przypina dymek z dokładnym szczytem. 10 wierszy + „Show all”.
   Notatki zapamiętane na telefonie (działa offline).
   Status przy każdym zdarzeniu: czerwona pigułka „● Ongoing · czas” z pulsującą kropką (wiersz podbarwiony),
   szara „Past · czas”, a „No new data”, gdy collector milczy > 10 min (nie wiadomo, czy skok trwa).
2. ⏸ **4b: Dodawanie notatek z telefonu** (odłożone przez użytkownika; wraca w 1.1 jako „Confirm suspicion / Something else”, patrz niżej) („Gotowanie”, „Dolałem wody”, …). Wymaga zapisu na collectorze (`POST /api/events`) i drogi do dashboardu. Syncthing działa tylko telefon → komputer, więc collector mógłby zapisywać notatki w `DysonData/` obok `env.csv`. Do przemyślenia przed startem.

## Droga do MVP (zapisane 3 grudnia 2026)

**MVP** = ktoś obcy pobiera APK z GitHuba, stawia collector i widzi dane ze swojego oczyszczacza.

### Musi być — w tej kolejności
1. ✅ **Adres collectora dowolnej osoby** (3 grudnia 2026): http dozwolone do dowolnego adresu (decyzja
   użytkownika: wariant A — IP Tailscale, `…ts.net` albo adres domowy; reszta aplikacji i tak https), domyślnie
   pusty adres → ekran „Collector not set up” zamiast Now/State/Charts/Reports (Outside działa), stare instalacje
   z historią zachowują `http://100.109.88.89:8000`, pole adresu samo dopisuje `http://` (`data/CollectorUrl.kt`).
   Pierwotny opis: `res/xml/network_security_config.xml` dopuszcza
   http tylko dla `100.109.88.89` i `*.ts.net` → dopuścić cały zakres Tailscale (100.64.0.0/10) albo wymagać
   nazwy MagicDNS; `AppSettings.DEFAULT_URL` = mój adres → domyślnie pusty (ustawiany w onboardingu).
2. ✅ **Dane logowania do oczyszczacza** (3 grudnia 2026, wariant A — w terminalu na collectorze):
   `collector/setup.py` (kraj, e-mail, hasło, kod z maila, wybór oczyszczacza, IP, test połączenia pod
   własnym identyfikatorem; `--ip`, `--check`); `logger.py` bez pliku `~/.dyson_local.json` kończy z podpowiedzią;
   `deploy.sh` kopiuje też `setup.py`. Hasło i token nie są zapisywane. Pierwotny opis: dziś `collector/logger.py` przy pierwszym starcie wymaga ręcznie zdobytego
   tokenu konta Dyson (`~/.dyson_token`) i ma `country="PL"` na sztywno → kreator: logowanie e-mailem + kod
   z Dysona, wybór kraju, IP oczyszczacza; zapis do `~/.dyson_local.json` jak dziś.
3. ✅ **Collector nie tylko na Termuxie** (3 grudnia 2026, wariant A — wszędzie jednym sposobem): `collector/run.py`
   pilnuje loggera, API i powiadomień; `--install` = autostart (systemd / Harmonogram zadań / launchd; Windows
   i macOS niesprawdzone); dane w `~/DysonData` (`--data-dir`), telefon z Termuxem bez zmian; bateria laptopa
   z Linuksa, inaczej „no battery”; `api.py` startuje także bez `env.csv`. Pierwotny opis: ścieżka danych `~/storage/shared/DysonData`,
   `termux-wake-lock`, bateria przez `termux-battery-status` — uogólnić (ścieżka z ustawień, bateria tylko
   na telefonie, autostart systemd / Task Scheduler / launchd). Szczegóły w „Onboarding” niżej.
4. ✅ **Welcome Screen + onboarding** (3 grudnia 2026, projekt `docs/superpowers/specs/2026-12-03-onboarding-design.md`):
   Welcome tylko przy świeżej instalacji (What's inside / Try the demo / Get started / Skip for now; „I already have a collector” jest w kroku „Choose the collector”); przewodnik 7 kroków
   dopasowany do urządzenia (`data/Onboarding.kt`, `OnboardingScreen.kt`), w każdym „See instructions on GitHub”
   → `docs/collector-setup.md`; wejścia: ekran „Collector not set up”, ramka w Settings, karta Collector.
   `start.sh` działa z folderu repo i przez dowiązanie Termux:Boot. Na Welcome „What's inside”: 5 kart
   przesuwanych (`LearnMoreScreen.kt`) z próbkami prawdziwych elementów aplikacji; na ostatniej przycisk „Try the demo”.
   Krok 7 (opcjonalny) „Notifications”: `setup.py --notify` (też na końcu pierwszej konfiguracji) losuje prywatny
   temat ntfy, dopisuje go do `~/notify_config.json` i wysyła próbne powiadomienie; w przewodniku uczciwa uwaga,
   że powiadomienia idą przez publiczny ntfy.sh. Przewodnik ma teraz 8 kroków. Pierwotny opis: wybór urządzenia, wymagania, konfiguracja collectora,
   rezerwacja IP oczyszczacza, test połączenia.
5. ✅ **Tryb demo** (zrobione 4 grudnia 2026; decyzja użytkownika: przed wydaniem 1.0) — projekt
   `docs/superpowers/specs/2026-12-04-demo-mode-design.md`, plan `docs/superpowers/plans/2026-12-04-demo-mode.md`:
   14 dni (6 prawdziwych z `~/Dyson/env.csv` + 8 zrobionych z nich), pasek DEMO MODE, wyjście bez śladu.
   Dane: `tools/make_demo_data.py` → `android/app/src/main/assets/demo/`; w aplikacji `data/Demo.kt`, `DemoBanner.kt`.
   Wejścia „Try the demo”: Welcome, „Collector not set up”, karta 5 „What's inside”.
6. **Pierwsze wydanie** (opis niżej): podpisany APK, numer wersji (dziś `versionName 1.0` / `versionCode 1`),
   GitHub Release, README z instrukcją instalacji — z prowadzeniem klik po kliku.

### BEFORE RELEASE MUST FIX (audyt repo, 4 grudnia 2026)
1. ✅ **Strefa czasowa na sztywno `Europe/Warsaw`** (`data/DailyReport.kt:20`, `data/Predictions.kt:53`,
   `collector/api.py:16`, `collector/notify.py:173`); wykresy liczą w strefie telefonu (`ChartsScreen.kt:582`).
   Poza Polską doba w raportach i godziny ciszy są przesunięte (Londyn o 1 h, Nowy Jork o 6 h), a wykresy
   nie zgadzają się z raportami. Poprawka: w aplikacji `ZoneId.systemDefault()`; w `notify.py` godzina z
   `datetime.now().astimezone()` (zegar collectora = dom użytkownika), Open-Meteo z `timezone=auto`.
2. ✅ **Powiadomienia pogodowe nigdy się nie włączają u nowych osób** (`collector/notify.py:166-168`,
   `collector/setup.py:285-317`): burza, porywy, smog i „good time to air” potrzebują `lat`/`lon` w
   `~/notify_config.json`, a zapisywał je tylko porzucony dashboard. `setup.py --notify` pisze tylko temat i serwer,
   więc 4 z 11 alertów milczą, choć setup je obiecuje. Poprawka: w `setup_notifications` zapytać raz o
   szerokość/długość geograficzną (Enter = pomiń) i zapisać; w `docs/collector-setup.md:170` zamiast dashboardu
   wskazać tylko `~/notify_config.json`.
3. ✅ **`/api/rows` czyta cały `env.csv` co 30 s** (`collector/api.py:198-219`, wywołanie z `NowScreen.kt:170`):
   plik z roku (61 MB) = 0,78 s na komputerze przy zerze nowych wierszy, telefon kilka razy wolniej, przy każdym
   odświeżeniu każdej otwartej aplikacji. Poprawka: wiersze są w kolejności czasu → wyszukiwanie binarne po
   bajtach (seek, pominąć urwaną linię, porównać czas, ~25 kroków), potem czytać dalej; ~15 linii, ten sam trik co
   `load_rows`; istniejący test stronicowania to pokrywa.
4. **Cała historia w pamięci aplikacji** (✅ `.intern()` zrobione; reszta → 1.1) (`data/HistoryStore.kt`): szczegóły i plan w sekcji „⚠️ WAŻNE w wersji 1.1”
   niżej (~235 MB na rok). Szybka ulga już teraz: `.intern()` dla `wacd` i `clsc` w `parseCsvLine`/`rowToReading`
   (kilka różnych wartości → ok. ⅓ mniej pamięci).
5. ✅ **Reguły alertów bez testów** (`collector/notify.py:320-419`): testy sprawdzają tylko godziny ciszy i nieudane
   wysłanie. Dodać jeden test `rule_water_tank` w `test_api.py`: wyjęty zbiornik do dolewki (`TNKP`) nie alarmuje
   przez 15 min, pusty (`TNKE`) alarmuje po 2 wierszach, wyjęty 15+ min alarmuje.
6. ✅ **Mój prywatny adres Tailscale w publicznym APK** (`data/CollectorUrl.kt:3-24`, `CollectorUrlTest.kt`):
   `LEGACY_COLLECTOR_URL = "http://100.109.88.89:8000"` przydaje się tylko mojemu telefonowi. Gdy mój telefon
   zapisze adres po aktualizacji: usunąć `LEGACY_COLLECTOR_URL`, `initialCollectorUrl` i ich 2 testy (~15 linii).
7. ✅ **Martwe ścieżki i nieaktualny komentarz w collectorze** (`collector/api.py:22-26`, `collector/logger.py:9`):
   `CANDIDATES` ma `<folder skryptu>/env.csv`, `~/Dyson/env.csv`, `~/storage/shared/Dyson/env.csv`, których logger
   nigdy nie pisze (stary plik tam mógłby zostać podany zamiast żywego); komentarz wskazuje nieistniejące
   `data_dir()`. Usunąć 3 wpisy, komentarz skierować na `CANDIDATES`.
8. ✅ **Martwy wariant w `deploy.sh`** (linie 5-10): sprawdza `api.py` w głównym folderze, którego nigdy nie ma →
   użyć wprost `$DIR/collector/api.py`.

### ⚠️ WAŻNE w wersji 1.1 — historia w pamięci (zmierzone 3 grudnia 2026)
Aplikacja trzyma w pamięci każdy odczyt z całej historii (`HistoryStore`, ~525 tys. na rok). Pomiar na komputerze
dla 1 roku: **~235 MB pamięci** (każdy `Reading` to obiekt z 11 opakowanymi `Double?` i 2 napisami, ~450 B
zamiast ~60 B danych), wczytanie 0,4 s, przeliczenie prognoz + raportu dnia 0,2–0,4 s (telefon 3–5× wolniej).
Zwykły limit pamięci aplikacji na Androidzie to ~256 MB → **po ~roku zbierania aplikacja zacznie się wywracać**
(nowi użytkownicy zaczynają od zera, więc problem pojawi się ok. 10 miesięcy po instalacji).
Do zrobienia przed tym terminem:
1. **Zwarty zapis odczytów**: tablice zwykłych liczb (kolumnami, brak wartości = NaN) zamiast osobnego obiektu
   na odczyt → ~6× mniej pamięci (~40 MB/rok); dostosować miejsca, które czytają `Reading`.
2. **Rzadsze przeliczanie na Now**: prognozy i raport dnia co ~10 min zamiast co 30 s (bateria).
3. **Własne notatki na telefonie przy skokach** (decyzja użytkownika 4 grudnia 2026): przy każdym skoku w Charts
   przyciski **„Confirm suspicion”** (potwierdzam podejrzaną przyczynę) i **„Something else”** (wybór innej przyczyny
   / własna notatka). To nowa wersja odłożonego 4b: notatki muszą trafić na collector (`POST /api/events`), żeby
   przewidywania i inne urządzenia je widziały.

### Warto, ale MVP przetrwa bez tego
- Zakładka Outside poza Polską: GIOŚ działa tylko w Polsce → za granicą jakość powietrza z samego Open-Meteo;
  na start wystarczy uczciwy komunikat.
- `minSdk 34` (tylko Android 14+) — obniżenie poszerzy grono, ale wymaga testów.
- Polska wersja językowa (Etap 6), widżet (Etap 5), drobiazgi z recenzji 4a.

### Świadomie poza MVP
Dashboard na komputerze (zostaje jako dodatek), notatki z telefonu (4b), AI Briefing.

## Przyszłe zadania (zapisane 3 grudnia 2026)

### Natywne powiadomienia Androida (daleka przyszłość)
Zamiast ntfy: powiadomienia wysyłane przez samą aplikację (praca w tle / FCM). Do tego czasu krok „Notifications”
w przewodniku i przypomnienie w Ustawieniach zostają przy `setup.py --notify` + ntfy.

### Ikona aplikacji ✅ (3 grudnia 2026)
Zrobione: `res/drawable/ic_launcher_foreground.xml` (wektor Air, #2C4374, ×2,2 w strefie bezpiecznej),
`ic_launcher_background.xml` (#DCE2FF); ten sam wektor jako `<monochrome>`. Pierwotny plan — ikona ta sama co w Settings → About:
ikona wiatru `Icons.Rounded.Air` w kółku w kolorze `primaryContainer` (zgodnie z decyzją użytkownika „ikona ta co
w About jest w porządku”). Do zrobienia: adaptive icon (`res/drawable/ic_launcher_foreground.xml` z wektorem Air,
tło w kolorze motywu) + wersja monochromatyczna dla ikon tematycznych Androida 13+ (`<monochrome>`).

### Welcome Screen + tryb demo (przed onboardingiem)
✅ **Tryb demo zrobiony 4 grudnia 2026** (patrz Droga do MVP, pkt 5). Opis poniżej to pierwotny pomysł.
Pierwsze uruchomienie zaczyna się od ekranu powitalnego: co robi aplikacja (kilka zdań + obrazki/ikony),
a pod spodem dwa wybory:
- **„Set up”** → onboarding (niżej),
- **„Try with demo data”** → pominięcie onboardingu i aplikacja działająca na **sztucznych danych**, żeby
  zobaczyć, jak wszystko wygląda, zanim ktoś postawi collector.
Tryb demo: wszystkie zakładki (Now, Outside, State, Charts, Reports) mają dane — np. kilka dni wygenerowanych
odczytów z realistycznymi skokami (gotowanie, okno), zbiornik, filtr; wyraźny pasek „Demo data” na górze
i łatwe wyjście do konfiguracji (z paska i z Settings). Demo nie może mieszać się z prawdziwą historią
(osobne pliki / pamięć). Do przemyślenia przed startem: dane generowane w aplikacji czy dołączony plik
(np. przycięty `data/env.csv`); Outside w demo — prawdziwa pogoda czy też sztuczna.

### Onboarding nowych użytkowników
Ekran(y) pierwszego uruchomienia, krok po kroku, dla kogoś, kto ma tylko oczyszczacz i telefon:
1. **Wybór urządzenia na collector** (decyzja użytkownika: instrukcja dopasowana do urządzenia). Collector to
   dowolne zawsze włączone urządzenie w tej samej sieci co oczyszczacz:
   - **stary telefon z Androidem** (jak dziś: Termux + Termux:API + Termux:Boot),
   - **Raspberry Pi** (Raspberry Pi OS / Linux),
   - **laptop / komputer, który zawsze jest włączony** (Linux, Windows, macOS).
   Użytkownik wybiera urządzenie, a dalsze kroki pokazują się tylko dla niego.
2. **Wymagania wstępne** (zależnie od urządzenia): Dyson PH2 (lub zgodny), Python 3, Tailscale na collectorze
   i na telefonie z aplikacją; opcjonalnie komputer z dashboardem i Syncthing.
3. **Konfiguracja collectora**, osobno dla każdego urządzenia: skopiowanie `logger.py` / `api.py` / `notify.py`
   (+ `start.sh`), dane logowania MQTT oczyszczacza, autostart i test `/api/now`. Autostart:
   - telefon: Termux:Boot (`~/.termux/boot/start-dyson.sh`),
   - Raspberry Pi / Linux: usługa systemd,
   - Windows: Harmonogram zadań (Task Scheduler) przy starcie; macOS: launchd.
   Do sprawdzenia przed startem: co w `collector/` zależy od Termuxa (ścieżki `~/storage/shared/DysonData`,
   bateria przez `termux-battery-status`, `deploy.sh` przez SSH na port 8022) i jak to uogólnić
   (np. bateria tylko na telefonie, ścieżka danych z ustawień).
4. **Rezerwacja adresu IP oczyszczacza** w routerze (DHCP reservation), żeby collector zawsze go znalazł.
5. Na końcu: adres collectora w aplikacji (dziś Settings → Advanced) + test połączenia.
**Prywatność (decyzja użytkownika: „privacy first”)** — przy kroku logowania do Dysona wyraźny komunikat, zgodny
z prawdą (hasło i kod idą raz do serwerów Dysona, więc NIE pisać „nigdy nie opuszczają urządzenia”):
> **Your data stays home.** Your Dyson password is sent only to Dyson, once, to fetch your purifier's local key —
> it is never saved. After that the collector talks to the purifier only on your home network. There is no
> Noxo AirLog server: readings go from your collector straight to your phone.
Do tego w Settings → About sekcja „Privacy”: brak własnego serwera i analityki; Outside wysyła przybliżone
współrzędne domu do Open-Meteo i GIOŚ (pogoda / jakość powietrza); Tailscale tylko łączy urządzenia
(ruch szyfrowany między nimi).
Przed startem: przemyśleć, ile z tego ma być w aplikacji, a ile w README / instrukcji na GitHubie.

### Lokalizacja w onboardingu ✅ (3 grudnia 2026, projekt `docs/superpowers/specs/2026-12-03-home-location-step-design.md`: krok 8 z 9 + wyszukiwarka miejscowości Open-Meteo, też w Settings)
Krok przewodnika (np. przed „Connect this app”, opcjonalny): lokalizacja domu dla zakładki Outside
(zanieczyszczenie i pogoda na zewnątrz — najbliższa stacja GIOŚ + Open-Meteo). Przycisk „Use my current
location” (jak w Settings → Home location) **z podpisem, że można też wpisać ręcznie** (pola szer./dł. geogr.
albo wybór na mapie — do decyzji). Uczciwa uwaga o prywatności: przybliżone współrzędne idą do Open-Meteo i GIOŚ.
Dziś domyślnie Warszawa; poza Polską brak GIOŚ (patrz „Warto” w Drodze do MVP).

### „What's inside” w About ✅ (3 grudnia 2026, projekt `docs/superpowers/specs/2026-12-03-whats-inside-about-design.md`)
W Settings → About przycisk **„What's inside”**, który otwiera te same 5 kart co na Welcome Screen
(`LearnMoreScreen.kt`). Stamtąd ostatnia karta nie powinna prowadzić do konfiguracji, jeśli collector już
działa (np. „Done” zamiast „Set up”).

### Przeprowadzka collectora na inne urządzenie, np. Raspberry Pi (zapisane 3 grudnia 2026)
Plan użytkownika: przenieść collector ze starego Androida (Termux) na Raspberry Pi. Historia nie ginie, jeśli
przed pierwszym `run.py` na Pi trafi tam stary `env.csv`.
1. **Instrukcja przeprowadzki** (do `docs/collector-setup.md`, nowa sekcja `##`): zatrzymać stary collector
   i jego autostart (dwa naraz wyrzucają się z MQTT) → kopia zapasowa `~/Dyson/env.csv` → skopiować `env.csv`
   do `~/DysonData/` na Pi → opcjonalnie `~/notify_config.json`, `~/notify_state.json`, `~/dyson_events.json`
   → `setup.py` + `run.py --install` → nowy adres w aplikacji → Syncthing: folder z Pi dopiero po skopiowaniu
   pliku (inaczej krótki plik z Pi nadpisze pełną historię na komputerze).
2. **Narzędzia na komputerze z moim telefonem wpisanym na sztywno** (aplikacja Android NIE jest dotknięta —
   nie używa SSH, łączy się tylko przez HTTP z adresem z ustawień):
   - `deploy.sh` — `xperia-collector`,
   - `app.py` — `COLLECTOR_SSH = "xperia-collector"` („Push to collector”, wysyłanie notatek),
   - `diagnose.py` — `PEER_HOST = "xperia-5-iii"`, port 8022, użytkownik `u0_a27`.
   Na swoją przeprowadzkę wystarczy przestawić alias `xperia-collector` w `~/.ssh/config` na Pi. Dla innych
   użytkowników dashboardu (poza MVP): nazwa collectora / port / użytkownik SSH w ustawieniach dashboardu
   i parametrach `deploy.sh` zamiast w kodzie.
3. **Drobiazg w aplikacji**: diagnostyka (`data/Diagnose.kt`) sprawdza port 8022 (sshd z Termuxa) — na Pi
   pokaże „pominięte” z podpowiedzią o Termuxie. Komunikat zależny od urządzenia albo bez tego testu poza Termuxem.

### Pierwsza publikacja na GitHubie (z prowadzeniem krok po kroku)
Kiedy aplikacja będzie gotowa: Claude prowadzi użytkownika przez pierwsze wydanie — podpisany APK
(keystore, którego nie wolno zgubić ani wrzucić do repo), numer wersji, GitHub Release z plikiem APK
i opisem zmian, README z instrukcją instalacji. Wszystko klik po kliku.

**Zasada wydań (przycisk „Check for updates”, `data/Updates.kt`):** tag każdego GitHub Release = `v` + `versionName`
z `app/build.gradle.kts` (np. `versionName = "1.1"` → tag `v1.1`), wydanie nie jako draft ani pre-release
(GitHub `releases/latest` je pomija). Przy każdym wydaniu podnieś też `versionCode` o 1.

## Etap 5 — Dodatki

- **Widżet na ekran główny**: buźka + PM2.5 + stan zbiornika (Jetpack Glance).
- **Nagłówek z werdyktem** jak w dashboardzie (`build_verdict`): jedno zdanie „co teraz najważniejsze” nad zakładkami.
- **Działanie offline po restarcie**: zapamiętanie ostatniego `/api/now` na dysku, żeby po uruchomieniu nie było szkieletu.
- **AI Briefing** (OpenRouter) — na sam koniec, opcjonalnie.

## Etap 6 — Polska wersja językowa (zapisane 2 grudnia 2026)

Aplikacja ma mówić po polsku. Dziś cały tekst interfejsu jest po angielsku i wpisany wprost w kod
(`Text("...")`), a `CLAUDE.md` mówi „UI copy is in English” — przy tym etapie trzeba tę zasadę zaktualizować.

Plan (do potwierdzenia przy starcie):
1. Przenieść teksty do zasobów Androida: `res/values/strings.xml` (angielski) + `res/values-pl/strings.xml`
   (polski); w kodzie `stringResource(R.string....)`. Język wybiera się wtedy sam według ustawień telefonu.
2. Opcjonalnie: przełącznik języka w Settings → General (Device / English / Polski), jak przy motywie.
3. Teksty liczone w Kotlinie (porady w Tips, takeaways w Reports, objaśnienia Maintenance) też dostają
   polskie wersje — testy zgodności z dashboardem porównują dziś angielskie teksty, więc trzeba je
   przestawić na porównywanie rodzaju porady i liczb, a nie samego tekstu.
4. Daty i liczby w formacie polskim (przecinek dziesiętny już jest; nazwy miesięcy i dni po polsku).
5. Robić ekran po ekranie: Now → Outside → State → Charts → Reports → Settings.

## Świadomie pominięte

- Małe wykresy w kartach Maintenance (filtr 90 dni, poziom wody) — za dużo jak na telefon.
- Powiadomienia push — już działają przez ntfy z collectora (`notify.py`); aplikacja nie musi tego dublować.

## Pamiętać przy zmianach

- Logika skopiowana z `app.py` (przewidywania, progi, skale, prognozy) musi zostać zgodna — lista w `CLAUDE.md`, sekcja „Duplicated logic to keep in sync”.
- Nowe kolumny w `/api/rows` (`SYNC_COLUMNS` w `api.py`) → `HistoryStore.rowToReading` + nowa wersja pliku (`readings_v3.csv`).
- Po zmianie `collector/*.py` → `./deploy.sh`.
