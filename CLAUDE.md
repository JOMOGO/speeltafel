# Speeltafel: afspraken voor dit project

Android-app met eigen schermen voor Board Game Arena (BGA). Wat de app doet, hoe hij is opgebouwd en wat wel en niet is getest, staat in `README.md`. Houd die bij als er iets verandert.

## Bouwen en testen

In PowerShell, vanuit de projectmap:

```powershell
$env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr"
.\gradlew.bat --console=plain -q :app:testDebugUnitTest :app:assembleDebug
```

- De app staat daarna in `app\build\outputs\apk\debug\app-debug.apk`; de pakketnaam is `app.speeltafel`.
- Een tweede, lege kopie voor het testen van het eerste gebruik: voeg `-PappIdSuffix=.fresh` toe.
- De app is tweetalig: Engels is de standaard, Nederlands is te kiezen onder Meer. Elke tekst komt in beide talen, met dezelfde sleutel (`res/values/strings.xml` en `res/values-nl/strings.xml`).
- De documentatie is Nederlands; code en commentaar in de code zijn Engels.

## Wat de app wel en niet mag doen met BGA

- Lees, bewaar, log of verstuur nooit de tokens van BGA (`requestToken`, `centrifuge_cred`), cookies of de inhoud van een pagina. De controle op de achtergrond is de enige uitzondering: die stuurt de sessie mee naar BGA zelf en haalt alleen uit het antwoord welke tafels wachten.
- De app doet zich niet voor als een andere browser.
- Inloggegevens typt alleen de gebruiker, in de pagina van BGA of van de inlogdienst.
- Diagnose en logregels bevatten alleen opbouw en aantallen, geen namen, teksten of nummers.
- De pakketnaam blijft neutraal: geen naam, e-mailadres of bedrijf erin.

## Testen op de emulator

- Emulator: `Medium_Phone_API_36`. Start hem los van de sessie en met `-no-snapshot-load`, anders gaat de geïnstalleerde app verloren.
- In de emulator ben ik ingelogd bij BGA. Wis nooit de gegevens van de app en log me niet uit.
- Op echte tafels: alleen de opbouw lezen en schermafbeeldingen maken. Tik alleen op de eigen balken en menu's van de app, nooit op het bord of op actieknoppen van een spel. Doe geen zetten.
- Controleer vóór elke tik dat de app vooraan staat en op de verwachte pagina is.
- Zet de emulator na een test terug zoals hij was: melding uit, de vraag over meldingen onbeantwoord, geen geplande taken, de toestemming voor meldingen ingetrokken, scherminstellingen als voorheen, en geen doorgestuurde poorten van `adb` meer.
- `am force-stop` haalt de geplande taken van de app weg. Gebruik het niet midden in een test van de achtergrondcontrole.
- `dumpsys jobscheduler` verstoort de timing als een taak al aan de beurt is maar nog niet loopt. Lees tijdens een tijdmeting alleen het logboek van de app (`logcat -s Speeltafel:D`).

## Opdrachten zonder steeds een toestemmingsvraag

Claude Code vraagt mij om toestemming voor elke opdracht die het niet kan beoordelen. Schrijf opdrachten daarom zo:

- Roep `adb.exe` en hulpscripts aan met het letterlijke, uitgeschreven pad tussen aanhalingstekens (`& "C:\...\adb.exe" -s emulator-5554 ...`). Nooit via een variabele (`& $adb ...`) en zonder `$env:` in het pad: zo'n opdracht is niet te beoordelen en geeft elke keer een vraag.
- Eén opdracht per aanroep, zonder ketens met `;`. Wachten, de controle vóór een tik en vervolgstappen horen in het hulpscript zelf, als één deelopdracht.
- Houd de vorm van een aanroep steeds gelijk: zelfde pad, zelfde volgorde van argumenten.
- De bouw: staat `JAVA_HOME` in de sessie al goed (op deze pc regelt `.claude/settings.local.json` dat), draai dan alleen de regel met `gradlew.bat`.
- De toegestane en geblokkeerde opdrachten staan in `.claude/settings.local.json`. Dat bestand is persoonlijk en gaat niet mee naar GitHub.

## Hulpscript voor de emulator

- Bedien de emulator met `tools\emu.ps1`, altijd letterlijk als `.\tools\emu.ps1 <deelopdracht> ...`, in kleine letters, één deelopdracht per aanroep. Schrijf geen eigen hulpscripts in een tijdelijke map. Wat het script kan, staat in `README.md` en in `.\tools\emu.ps1 help`.
- Tikken en vegen gaat met `tap`, `tapown`, `swipe` en `back`; die werken alleen op de eigen onderdelen van de app. `tappage` en `swipepage` tikken in de pagina van BGA: gebruik ze alleen na mijn uitdrukkelijke toestemming, per keer.
- Het script weigert spelknoppen en ongedaan maken, maar dat is een vangnet. Tik nooit bewust op knoppen van een spel, ook niet in de eigen statusbalk van de app.
- Lees `state` vóór en na een test (tijdens een tijdmeting zonder `-Jobs`), en draai `selftest` na elke wijziging aan het script.
- Schermafbeeldingen gaan naar een map buiten de projectmap.

## De telefoon

- De telefoon krijgt alleen een installatie van de app, op zijn eigen `adb`-adres (de regel in `adb devices` die geen emulator is). Stuur hem verder niets: geen tikken, geen instellingen, geen logboeken.
- Alle andere `adb`-opdrachten gaan uitdrukkelijk naar de emulator (`ANDROID_SERIAL=emulator-5554`).

## Melden

- Zeg bij elk resultaat wat op de emulator is getest, wat op de telefoon, en wat niet.
- Wat op de telefoon alleen is geïnstalleerd, is daar niet getest.

## Repository

- Private repository op GitHub: `JOMOGO/speeltafel`, branch `main`.
- Commit en push alleen als ik erom vraag.
