# Speeltafel

Een Android-app die Board Game Arena (BGA) laat zien met eigen schermen voor telefoon en tablet, in plaats van de website in een browservenster.

Onofficieel project, niet verbonden aan Board Game Arena. De app leunt op hoe de pagina's van BGA nu zijn opgebouwd en kan dus breken als BGA iets verandert.

- Taal en techniek: Kotlin, Jetpack Compose (Material 3), één Activity.
- Android 8.0 (API 26) en hoger; gebouwd tegen API 35.
- Pakketnaam `app.speeltafel`, versie 0.1.0. Alleen Android.

## Hoe het werkt

De app laadt de echte pagina's van BGA in één `WebView` die onder de eigen schermen blijft staan. Een script (`bridge.js`) leest in elke BGA-pagina wat er te zien is en stuurt dat als gegevens naar de app. De app tekent daar eigen schermen van. Tik je in zo'n scherm op iets, dan drukt het script op de knop of link van de pagina zelf.

De app gebruikt dus geen eigen koppeling met BGA: hij doet wat een bezoeker in de pagina zou doen. Alleen de controle op de achtergrond (zie [Melding als je aan zet bent](#melding-als-je-aan-zet-bent)) vraagt zelf een pagina op.

Het spelbord zelf blijft de pagina van BGA. Daardoor werken spellen zonder dat de app ze hoeft te kennen.

## Wat erin zit

| Onderdeel | Wat je ziet |
|---|---|
| Mijn tafels | Eigen lijst van je lopende tafels, gesplitst in "Jij bent aan zet" en "Wachten op anderen", met speldoos, voortgang en spelers. |
| Spelen | Eigen overzicht van alle spellen met zoeken en de filters Alle, Favorieten en Gespeeld. Een spel openen toont de spelpagina van BGA. |
| Tafel | Het bord van BGA, met een eigen bovenbalk, eigen actieknoppen en een eigen spelerspaneel. Staat er iets in de statusbalk dat de app niet herkent, dan toont hij de balk van BGA zelf. |
| Meldingen van BGA | De meldingen van de site verschijnen als eigen kaart. De vraag "Stay connected?" beantwoordt de app zelf. |
| Inloggen | De inlogpagina van BGA. Inloggen via Google, Facebook, Apple, Discord of Asmodee opent in een eigen venster binnen de app. |
| Melding als je aan zet bent | Uit, tenzij je het aanzet. Twee manieren, zie hieronder. |
| Meer | Startpagina van BGA, vernieuwen, de melding en de manier ervan, originele weergave (de pagina zonder aanpassingen) en diagnose. |

De indeling past zich aan: onderbalk op een staande telefoon, zijbalk op een liggend scherm of tablet, en het spelerspaneel naast het bord als daar ruimte voor is.

## Melding als je aan zet bent

Bij de eerste keer vraagt de app of je een melding wilt. Zeg je ja, dan kies je een manier. Wijzigen kan onder Meer.

| | Direct: de app blijft actief | Af en toe controleren |
|---|---|---|
| Wanneer komt de melding | Meteen | Na de gekozen tussenpoos, soms later |
| Wat de app doet | Houdt de open pagina verbonden, zoals een browsertab, en let op het teken dat BGA in de paginatitel zet | Vraagt zelf de pagina met je tafels op |
| Vaste melding van Android | Ja, stil; je kunt hem verbergen in de instellingen van Android | Nee |
| Werkt met de app dicht | Nee, het stopt als je de app afsluit | Ja, ook na het herstarten van de telefoon |
| Verzoeken aan BGA | Geen extra | Eén per controle |

De twee manieren lopen nooit tegelijk. Uitzetten haalt alles weg: er blijft geen dienst en geen geplande taak achter.

### Tussenpozen bij "Af en toe controleren"

Eén controle kost 332 KB, gemeten aan de netwerkkant.

| Tussenpoos | Data per dag |
|---|---|
| 5 min | ongeveer 93 MB |
| 10 min | ongeveer 47 MB |
| 15 min | ongeveer 31 MB |
| 20 min | ongeveer 23 MB |
| 30 min (standaard) | ongeveer 16 MB |
| 45 min | ongeveer 10 MB |
| 1 uur | ongeveer 8 MB |

Android herhaalt een taak nooit vaker dan elke 15 minuten. Vanaf 15 minuten gebruikt de app daarom één herhalende taak (nummer 7301). Voor 5 en 10 minuten plant de app na elke controle zelf de volgende in (taak 7302). De herhalende taak blijft er dan naast staan op 15 minuten en doet alleen een controle als die reeks is stilgevallen of achterloopt.

Android voert een uitgestelde taak tot driekwart van de wachttijd later uit (gemeten op de emulator). De app vraagt daarom 4/7 van de tussenpoos als wachttijd, zodat het laatste moment op de tussenpoos zelf valt. Komt de taak eerder, dan wacht hij de rest af zonder iets op te vragen.

Wat een controle doet, is zo klein mogelijk gehouden:

- Eén verzoek, voor dezelfde pagina met tafels die de app zelf toont, met de sessie die je in de app hebt.
- Een doorverwijzing wordt niet gevolgd: die betekent dat je bent uitgelogd, en dan stoppen de controles.
- Uit het antwoord wordt alleen gehaald welke van je tafels op je wachten. De rest wordt niet bewaard of gelogd.
- Alleen een tafel die bij de vorige blik nog niet wachtte, geeft een melding.
- Staat de app in beeld, dan wordt er niets opgevraagd.

### Grenzen van Android

Android beperkt achtergrondwerk van apps die je een tijd niet opent. Afgelezen op een emulator met Android 16:

| App niet geopend sinds | Toegestaan |
|---|---|
| minder dan 12 uur | geen merkbare grens |
| 12 uur | 10 keer per 4 uur |
| een dag | 8 keer per 12 uur |
| twee dagen | 3 keer per dag |

Een slapende telefoon stelt taken ook uit. Andere toestellen en Android-versies kunnen andere waarden hebben.

## Opbouw van de code

Alles staat onder `app/src/main`.

| Bestand | Rol |
|---|---|
| `assets/bridge.js` | Draait in elke BGA-pagina en elk frame. Leest tafels, spellen, de statusbalk, spelers en meldingen, stuurt die elke halve seconde naar de app, en voert opdrachten van de app uit (`openTable`, `action`, `view`, `menu`, `toast`, `original`, `probe`). |
| `assets/shell.css` | Verbergt de delen van de pagina waar de app eigen schermen voor heeft. |
| `Browser.kt` | Beheert de `WebView`: wat in de app blijft en wat naar de browser gaat, het inlogvenster, en de berichten van en naar het script. |
| `Site.kt` | Adressen van BGA en de regels voor links en inlogadressen. |
| `ShellState.kt` | De toestand die de schermen tonen. |
| `Prefs.kt` | Opgeslagen instellingen. |
| `TurnAlerts.kt` | De melding: de keuze, de toestemming van Android, de dienst die de app actief houdt en de meldingskanalen. |
| `TurnCheck.kt` | De controle op de achtergrond: planning, het verzoek en het uitlezen van het antwoord. |
| `MainActivity.kt` | Start de app en houdt bij of hij in beeld is. |
| `ui/ShellApp.kt` | De indeling, de tabbladen, het menu Meer, de keuzevensters en de diagnose. |
| `ui/TablesScreen.kt`, `ui/GamesScreen.kt`, `ui/GameChrome.kt` | De schermen Mijn tafels en Spelen, en de balken rond het bord. |
| `ui/Theme.kt` | Kleuren en vormgeving. |

De tests staan in `app/src/test/java/app/speeltafel/TurnCheckTest.kt`.

## Bouwen en installeren

Nodig: Android Studio (voor de JDK en de SDK) met SDK-platform 35. Na een verse kopie moet Gradle weten waar de SDK staat: maak `local.properties` aan met een regel `sdk.dir=...`, of zet de omgevingsvariabele `ANDROID_HOME`. Dat bestand staat bewust niet in de repository.

In PowerShell, vanuit de projectmap:

```powershell
$env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr"

.\gradlew.bat :app:assembleDebug        # bouwt app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:testDebugUnitTest    # draait de tests

adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Een tweede, lege kopie naast de gewone (handig om het eerste gebruik te testen):

```powershell
.\gradlew.bat :app:assembleDebug -PappIdSuffix=.fresh
```

Er is alleen een debug-versie. Een ondertekende release-versie is nog niet ingericht; die is nodig voordat de app gedeeld wordt.

## Uitgangspunten

- Inloggegevens typ je alleen in de pagina's van BGA of van de inlogdienst. De app leest ze niet.
- Het script leest geen tokens of cookies uit de pagina. De controle op de achtergrond stuurt de sessie van de `WebView` mee naar BGA zelf en nergens anders heen.
- De app doet zich niet voor als een andere browser.
- Links buiten BGA openen in de browser.
- De eigen schermen halen alleen afbeeldingen op van de mediaserver van BGA (`x.boardgamearena.net`), zonder cookies.
- De diagnose bevat opbouw en aantallen, geen namen, teksten of nummers van tafels en spelers.
- De pakketnaam is neutraal, omdat een `WebView` die kan meesturen naar de sites die hij laadt.

## Getest en niet getest

Getest op een emulator (Android 16, telefoonformaat, staand en liggend, en tabletformaat):

- Mijn tafels, Spelen en het tafelscherm.
- Meldingen van BGA als eigen kaart, en het vanzelf beantwoorden van "Stay connected?".
- Het inlogvenster voor de vijf inlogdiensten, tot aan de inlogpagina van de dienst.
- De melding op de manier "Direct", met een nagebootst teken in de paginatitel.
- "Af en toe controleren": wisselen tussen tussenpozen, uitzetten, de app opnieuw openen, en controles met de app dicht. Bij 5 minuten kwamen de controles op 4m59 tot 5m01, met het scherm aan, op batterij en de app kort daarvoor gebruikt.

Niet getest of niet bewezen:

- Een echte melding uit een controle op de achtergrond. Het herkennen van een wachtende tafel is alleen met tests op nagemaakte pagina's gedekt.
- De tussenpoos van 10 minuten in de tijd; alleen de planning is teruggelezen.
- Een telefoon die met het scherm uit ligt, een herstart van de telefoon, en het stoppen na uitloggen.
- Een volledige inlogronde via een inlogdienst na de laatste aanpassing van het inlogvenster.
- Een echte beurtwissel bij de manier "Direct".
- Alles op een echt toestel: de app is op een Samsung met Android 17 geïnstalleerd, maar daar niet doorgemeten.

## Als BGA iets verandert

De app herkent de pagina's aan deze onderdelen. Verandert BGA ze, dan is dit de plek om te kijken (`bridge.js` en `shell.css`):

- De tafelpagina `/tableview?table=...` met het spel in het frame `#gameIframe`.
- De objecten `gameui` en `globalUserInfos` (met `table_infos` en `game_list`).
- De klassen `mobile_version`, `desktop_version`, `logged_user` en `not_logged_user` op `body`.
- `#page-title`, `#pagemaintitletext`, `#generalactions`, `#right-side`, `#topbar`.
- `.bga-table-list-item` voor de tafels en `.bga-toast-holder .bga-toast` voor meldingen.
- Het driehoekje dat BGA in de paginatitel zet als er een tafel op je wacht.
- Het adres `/account/oauth2/callback.html` waar een inlogdienst naar terugkeert.
- De pagina `/gameinprogress`, waar de controle op de achtergrond `table_infos` uit haalt.

Wat je dan meestal ziet: een leeg eigen scherm, of de balk van BGA in plaats van de eigen knoppen. Onder Meer → Diagnose staat wat het script op de huidige pagina herkent. Met "Originele weergave" blijft de app bruikbaar zolang een aanpassing niet werkt.

## Open punten

- Een ondertekende release-versie.
- Een eigen scherm voor tafel maken en meedoen.
- Het logboek en de chat van een tafel als eigen scherm.
- Een melding die meteen de juiste tafel opent.
- Inzoomen op alleen het bord.
- "Stay connected?" herkennen in andere talen dan Engels.
- Diagnose uit het hoofdmenu halen.
