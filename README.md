# Speeltafel

Een Android-app die Board Game Arena (BGA) laat zien met eigen schermen voor telefoon en tablet, in plaats van de website in een browservenster.

Onofficieel project, niet verbonden aan Board Game Arena. De app leunt op hoe de pagina's van BGA nu zijn opgebouwd en kan dus breken als BGA iets verandert.

- Taal en techniek: Kotlin, Jetpack Compose (Material 3), één Activity.
- De app zelf is in het Engels (standaard) of het Nederlands, te kiezen onder Meer.
- Android 8.0 (API 26) en hoger; gebouwd tegen API 35.
- Pakketnaam `app.speeltafel`, versie 0.1.0. Alleen Android.

## Hoe het werkt

De app laadt de echte pagina's van BGA in één `WebView` die onder de eigen schermen blijft staan. Een script (`bridge.js`) leest in elke BGA-pagina wat er te zien is en stuurt dat als gegevens naar de app. De app tekent daar eigen schermen van. Tik je in zo'n scherm op iets, dan drukt het script op de knop of link van de pagina zelf.

De app gebruikt dus geen eigen koppeling met BGA: hij doet wat een bezoeker in de pagina zou doen. Alleen de controle op de achtergrond (zie [Melding als je aan zet bent](#melding-als-je-aan-zet-bent)) vraagt zelf een pagina op.

Het spelbord zelf blijft de pagina van BGA. Daardoor werken spellen zonder dat de app ze hoeft te kennen.

## Wat erin zit

| Onderdeel | Wat je ziet |
|---|---|
| Mijn tafels | Eigen lijst van je lopende tafels, gesplitst in "Jij bent aan zet" en "Wachten op anderen", met speldoos, voortgang en spelers. Zijn je tafels van minstens twee spellen, dan staat erboven een schuifbare rij met "Alle" en één keuze per spel (op naam, met het aantal tafels). Je kiest één spel tegelijk; de indeling in "aan zet" en "wachten" blijft, alleen met de tafels van dat spel. De keuze blijft staan zolang de app loopt, ook na draaien en na een tafel openen en teruggaan. Heeft het gekozen spel geen tafels meer in een lijst die net van de pagina is overgenomen, dan valt de keuze meteen terug op "Alle"; een tafel zonder naam van het spel staat alleen onder "Alle". Teruggaan van een tafel, Vernieuwen en terugkeren naar dit tabblad laden de pagina met tafels opnieuw, maar niet zichtbaar: de lijst die de app al had blijft staan, op dezelfde scrollplek, met alleen een dun balkje bovenaan. De nieuwe lijst neemt de app pas over als de pagina hem echt heeft getekend (zie [Mijn tafels: wanneer de lijst klaar is](#mijn-tafels-wanneer-de-lijst-klaar-is)); dan schuift alleen wat veranderd is, zoals een tafel die na je zet naar "Wachten op anderen" gaat. Bij het starten van de app, als er nog geen lijst is, staan er een paar lege kaartvormen tot de lijst er is; "Je hebt geen lopende tafels" staat er alleen als de pagina dat echt zegt. Onder elke kaart staat een rij met de avatars en namen van de spelers; met de schakelaar "Spelers tonen bij tafels" onder Meer → Weergave valt die rij weg, met de lijn erboven, en wordt de kaart lager. |
| Spelen | Eigen overzicht van alle spellen met zoeken en de filters Alle, Favorieten en Gespeeld. Een spel openen toont het scherm Nieuw spel. Terug van een spel staan zoektekst, filter en scrollplek nog zoals ze waren. |
| Nieuw spel | Eigen scherm voor de spelpagina van BGA (`/gamepanel`), zonder de tabbladen; terug gaat naar Spelen. Bovenaan het spel uit de catalogus (doos, naam, aantal spelers, speelduur, Premium of Beta) met het hartje voor favoriet en de merkjes van de pagina. Een spel dat je nog nooit speelde krijgt Leren en Spelen. Een gespeeld spel krijgt het startpaneel: Soort, Spelvorm, Spelers (met vrije plaatsen), Snelheid als vakjes met de schakelaar "Maakt niet uit", de opties van het spel (keuze of aan/uit, elk met "Maakt niet uit"), de wachtende tafels met Meedoen, en Start vast onderaan. Liggend of op een tablet staan kop en Start links, de instellingen rechts. "Meer over dit spel" toont de pagina van BGA zelf, onder een smalle balk "Terug naar het overzicht". Tot de pagina gelezen is staat de kop met een laadteken; leest de app binnen een paar seconden niets bruikbaars, of staat de pagina in een toestand die de app niet kent, dan toont hij de pagina van BGA zelf. Elke bediening stuurt een opdracht naar de pagina en kijkt in de volgende melding of het gelukt is (zie [Nieuw spel: proberen en nakijken](#nieuw-spel-proberen-en-nakijken)). |
| Tafel | Het bord van BGA met een eigen bovenbalk van één regel en een eigen onderbalk. De bovenbalk toont het spel, de beurttekst met de klok, de spelers als kleine avatars (wie aan zet is licht op; bij meer dan vier spelers alleen wie aan zet is), zonder scores (die staan in de spelerspanelen van BGA), met daarnaast de knoppen Chat en Logboek. Een tik op de avatars toont de spelerspanelen van BGA in plaats van het bord, en nog een tik het bord weer; zolang de panelen in beeld zijn, zijn de avatars getint. Chat opent en sluit de tafelchat van BGA zelf, als venster over het bord; Logboek doet hetzelfde met het logboek van het spel. In de desktopopmaak van BGA (een liggende telefoon, en mogelijk een tablet) staan de spelerspanelen en het logboek in een kolom rechts van het bord. De app haalt die kolom uit beeld, zodat het bord de volle breedte krijgt, en toont op verzoek de panelen (avatars) of het logboek (Logboek) in plaats van het bord: de panelen in hun eigen breedte in het midden, het logboek over de volle breedte. Wordt het bord breder of smaller, dan meldt de app het venster als van maat veranderd, zoals een browser doet, zodat het spel zijn bord opnieuw indeelt. Staat het open of in beeld, dan is de knop getint. Chat, Logboek en de panelen staan nooit tegelijk open, in de desktopopmaak en in de telefoonopmaak: wat je opent, sluit eerst wat er al open stond, zodat er nooit twee knoppen getint zijn. Chat vanuit de panelen (en in de desktopopmaak vanuit het logboek) toont het bord weer, met het chatvenster erover. In de telefoonopmaak zijn chat en logboek allebei vensters van BGA; de app sluit het ene met de eigen bediening van BGA voordat hij het andere opent. De terugknop (pijl en systeem) sluit eerst wat open staat (het chatvenster, het logboek, de panelen) en verlaat daarna de tafel. Een knop staat er alleen als de app dat deel van BGA op de pagina vindt; de eigen ronde knoppen van BGA en de balk "Chat at this table" gaan dan uit beeld, ook als het venster open staat (BGA laat in de telefoonopmaak dan zijn ronde knop met een pijltje naar het venster staan). Bij nieuwe chatberichten toont de chatknop het aantal dat BGA zelf aangeeft. De drie puntjes openen Meer, met op een tafel de schakelaar voor het spelmenu van BGA. De onderbalk toont de statustekst met de knoppen. Staan er alleen hulpknoppen van BGA in (een speler speelt niet, naar de volgende tafel) en ben je niet aan zet, dan klapt hij in tot één regel; een tik op de statustekst klapt hem uit. Biedt BGA "naar mijn volgende tafel" aan, dan blijft die ingeklapt in beeld als pijlknop rechts in die regel (met de tekst van BGA als beschrijving voor schermlezers, als BGA er een tekst bij geeft); uitgeklapt staat de variant met tekst als knop tussen de andere knoppen en de variant zonder tekst als pijl. Leidt die knop van BGA alleen terug naar de lijst met tafels (er wacht geen andere tafel op je), dan laat de app hem helemaal weg, ingeklapt en uitgeklapt: terug kan al met de pijl linksboven. Staat er dan verder niets in de balk, dan is het alleen de statusregel, zonder pijltje om uit te klappen. Kan de app niet vaststellen waar de knop heen leidt, dan toont hij hem wel. Hetzelfde geldt voor de ene balk liggend. Knoppen van het spel zelf worden nooit ingeklapt. Staat er iets in de statusbalk dat de app niet herkent, dan toont hij de balk van BGA zelf. |
| Meldingen van BGA | De meldingen van de site verschijnen als eigen kaart. De vraag "Stay connected?" beantwoordt de app zelf. |
| Inloggen | De inlogpagina van BGA. Inloggen via Google, Facebook, Apple, Discord of Asmodee opent in een eigen venster binnen de app. |
| Melding als je aan zet bent | Uit, tenzij je het aanzet. Twee manieren, zie hieronder. |
| Taal | De eigen teksten van de app (schermen, keuzevensters, Meer, diagnose en meldingen) in het Engels of het Nederlands. Standaard Engels, ook op een telefoon die op Nederlands staat: de app volgt niet de taal van Android. (Licht of donker kies je los daarvan onder Meer → Weergave; standaard volgt dat wél Android.) Wisselen kan onder Meer → Taal en werkt meteen; de app bouwt zijn scherm dan opnieuw op en laadt de open pagina opnieuw, op dezelfde plek en ingelogd. Teksten die van BGA zelf komen (de statustekst, knoppen van het spel, namen van spellen, meldingen van de site) en de pagina's van BGA blijven in de taal van je account bij BGA. |
| Meer | Startpagina van BGA (op een tafel in plaats daarvan het spelmenu van BGA), vernieuwen, de melding en de manier ervan, Weergave, originele weergave (de pagina zonder aanpassingen), de taal en diagnose. Weergave opent een venster met eerst de keuzes en dan de schakelaars voor de eigen schermen; alles werkt meteen en blijft bewaard. De keuze "Thema": "Standaard van het systeem" (standaard; volgt Android), "Licht" of "Donker". Die geldt voor alle eigen schermen, de vensters, de achtergrond van het venster en de pictogrammen in de status- en navigatiebalk van Android, zonder herstart of opnieuw laden; de pagina's van BGA blijven zoals BGA ze toont, en meldingen tekent Android zelf. Daarna de schakelaar "Spelers tonen bij tafels" (standaard aan). De diagnose toont het rapport als lijst van regels, waarvan alleen de regels in beeld getekend worden; de hele lijst schuift samen opzij, een regel van meer dan 300 tekens loopt door op de volgende regel. Kopiëren neemt het hele rapport; selecteren kan alleen binnen de regels die tegelijk in beeld zijn. |

De indeling past zich aan: tabbladen onderaan op een staande telefoon, als zijbalk op een liggend scherm of tablet. Op een tafel krijgt een laag scherm (een liggende telefoon) één balk bovenaan met terug, het spel, de statustekst met de knoppen, de avatars, Chat, Logboek en Meer; het bord krijgt de rest van het scherm. Een staande telefoon en een tablet krijgen een bovenbalk en een onderbalk.

## Mijn tafels: wanneer de lijst klaar is

Opnieuw geladen tekent de pagina met tafels eerst de koppen en pas ongeveer een seconde later de tafels (gezien in het logboek van de app op de emulator). Wie hem daartussen leest, ziet een lege lijst die niet leeg is. Het script (`readTables` en `tablesReady` in `bridge.js`) vergelijkt daarom wat getekend is met de gegevens van de pagina zelf: de tafels in `globalUserInfos.table_infos.tables`, die er al staan voordat de koppen getekend zijn (gezien op de emulator). Daaruit worden alleen de nummers van de tafels vergeleken met de getekende kaarten; verstuurd worden alleen aantallen.

- Een kaart voor elke tafel in de gegevens, en de kaarten lezen hetzelfde als een halve seconde eerder: klaar. Kaarten voor tafels die niet in de gegevens staan, houden dat niet tegen. Die halve seconde is nodig omdat de pagina een kaart eerst zonder de regel onder de voortgangsbalk tekent en die regel kort daarna invult; zonder dat werd de lijst één keer lager en daarna weer hoger (gezien op de emulator).
- Geen tafels in de gegevens, geen getekend, de koppen staan er en de pagina is geladen: klaar en echt leeg.
- Wel tafels in de gegevens maar nog geen getekend: niet klaar. De app houdt zijn lijst; duurt dit 8 seconden na het laden, dan toont hij de pagina van BGA zelf, zoals bij een pagina die hij niet kan lezen.
- Tafels in de gegevens zonder kaart, terwijl het script de pagina nog niet helemaal heeft doorgeschoven (zie hieronder): niet klaar, ook niet als de pagina al eerder klaar was. De app houdt dan zijn lijst.
- Al het andere (de gegevens zijn niet te lezen, of een deel van de tafels erin heeft na het doorschuiven nog geen kaart): klaar zodra de aantallen na het laden 3 seconden gelijk blijven.

BGA tekent een kaart pas als zijn plek op de pagina in beeld komt. Op een laag scherm (een liggende telefoon, venster 834 bij 363 CSS-px) past alleen het bovenste deel van de pagina in beeld en bleven de kaarten daaronder weg: bij een koude start liggend stonden er 4 koppen en 0 kaarten, kort daarna tijdens het schuiven 1 van de 3 (gezien in het logboek van de app op de emulator). Staand past alles in beeld en speelt dit niet. Omdat de pagina onder de eigen schermen ligt, schuift niemand hem. Het script (`scrollTablesIntoView` in `bridge.js`) doet dat daarom zelf zodra de pagina geladen is en de gegevens tafels zonder kaart noemen: het schuift de pagina telkens 80% van een scherm omlaag, blijft 150 ms op elke plek, en zet hem daarna terug waar hij stond. Zodra elke tafel een kaart heeft, stopt het meteen. Het drukt nergens op; het is wat een bezoeker doet die de pagina doorbladert. Hooguit twee keer per pagina (de tweede keer na anderhalve seconde, voor kaarten die laat komen), niet in de originele weergave. Een getekende kaart blijft staan als hij weer uit beeld schuift (gezien op de emulator), dus na het terugschuiven staan alle kaarten er.

Is een pagina eenmaal klaar, dan blijft hij dat; een tafel die afloopt terwijl de pagina open is, verdwijnt dus ook uit de lijst (een lijst die dan leeg wordt, pas na die 3 seconden). Alleen een lijst die klaar is vervangt die van de app (`TableRead`); wat het scherm dan toont, een laadbeeld, "geen tafels" of de lijst, en wanneer de keuze van het filter vervalt, staat in `TablesView` in `ShellState.kt`. Een ongewijzigde lijst is gelijk aan de vorige en verandert niets aan het scherm; elke tafel en elke kop heeft een eigen sleutel in de lijst. De debugversie logt per gelezen lijst alleen aantallen (`tables: ready=... data=... sections=... cards=... parsed=... missing=... extra=... scrolls=...`, met `scrolls` het aantal keren dat de pagina is doorgeschoven), de diagnose toont onder `tables` ook `data`, `missing`, `extra`, `latched` en `scrolls`.

## Nieuw spel: proberen en nakijken

Niemand heeft de menu's, schakelaars en de snelheid van de spelpagina zien reageren op een druk die de app doorgeeft (een doorgegeven tik is voor de pagina geen echte tik). Daarom kijkt het scherm zichzelf na:

- Elke bediening stuurt één opdracht met een volgnummer en wat de app van dat deel las. Het script drukt alleen als het deel nog is wat de app las, en meldt de uitkomst met hetzelfde nummer terug.
- Tot de volgende melding, en hooguit 2 seconden (bij Start, Leren, Spelen, Meedoen en het hartje 5 seconden), staat alles stil; bovenaan loopt een dun balkje.
- Is de waarde veranderd, of ging een menu open met leesbare keuzes, dan toont het scherm dat. Een menu verschijnt als eigen lijst onderaan; kiezen drukt op die keuze in de pagina, wegvegen sluit het menu van de pagina.
- Meldt het script dat het niet lukte (het deel was veranderd, ontbrak, stond al zo, was niet te lezen of uitgeschakeld), of verandert er niets op tijd, of zijn de keuzes van een menu niet te lezen, dan toont de app de pagina van BGA op dat deel, onder de balk "Terug naar het overzicht". Dat deel blijft daarna, zolang de pagina open is, een regel met de huidige waarde en "wijzig op de pagina".
- Start, Leren, Spelen en Meedoen: het script meldt na 3 seconden of de pagina veranderde. Zo niet, dan toont de app de pagina op die knop. Gaat de pagina naar een tafel, dan neemt het tafelscherm het over; naar een andere pagina of in een toestand die de app niet kent (zoals zoeken naar spelers), dan toont de app de pagina zelf.
- Het hartje: telt als gelukt als het uiterlijk van de knop op de pagina of de favoriet in de catalogus verandert.
- Een aan/uit-optie waarvan de stand niet te lezen is, en een snelheid waarvan de plek niet te lezen is, beginnen meteen als regel "wijzig op de pagina".

Teksten van de pagina (opties, opschriften, wachtende tafels) zijn alleen voor weergave; het logboek van de app noemt alleen de soort opdracht en de uitkomst.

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
| `assets/bridge.js` | Draait in elke BGA-pagina en elk frame. Leest tafels, spellen, de statusbalk, spelers en meldingen, stuurt die elke halve seconde naar de app (en schuift de pagina met tafels door als BGA nog niet alle kaarten heeft getekend), en voert opdrachten van de app uit (`openTable`, `action`, `view`, `menu`, `chat`, `toast`, `original`, `probe`, en voor de spelpagina `panelMenu`, `panelPick`, `panelToggle`, `panelSpeed`, `panelSection`, `panelReveal`, `panelPress`). Leest op `/gamepanel` de spelpagina (`readPanel`). |
| `assets/shell.css` | Verbergt de delen van de pagina waar de app eigen schermen voor heeft, toont op een tafel het bord, de spelerspanelen of (in de desktopopmaak) het logboek, één tegelijk, en verbergt op de spelpagina de vaste kop, de voettekst en de zwevende chatknop van BGA. |
| `Browser.kt` | Beheert de `WebView`: wat in de app blijft en wat naar de browser gaat, het inlogvenster, en de berichten van en naar het script. |
| `Site.kt` | Adressen van BGA en de regels voor links en inlogadressen. |
| `ShellState.kt` | De toestand die de schermen tonen, waaronder de spelpagina zoals het script hem las (`GamePanel`), en welke lijst Mijn tafels overneemt en toont (`TableRead`, `TablesView`). |
| `NewGame.kt` | De logica van het scherm Nieuw spel, los van Compose: welke weergave de spelpagina krijgt (`panelView`), hoe een opdracht wordt beoordeeld (`judge`) en wat er daarna gebeurt (`NewGameFlow`). |
| `Prefs.kt` | Opgeslagen instellingen, waaronder de gekozen taal en de schakelaars van Weergave. |
| `Display.kt` | De instellingen van Meer → Weergave, los van Compose: de schakelaars als lijst (`DisplayOption`: sleutel, titel, uitleg, standaardwaarde), de keuzes uit meerdere waarden als lijst (`DisplayChoice`: sleutel, titel, waarden, standaardwaarde; nu alleen het thema, `ThemeChoice`), en hun stand (`DisplaySettings`). Een onbekende bewaarde waarde telt als de standaardwaarde. Een nieuwe schakelaar of keuze is één regel in die lijst, met zijn teksten en de plek die hem leest. |
| `Lang.kt` | De talen van de app en de helper die een `Context` in de gekozen taal geeft (`createConfigurationContext`, alleen de taal). Gebruikt in `attachBaseContext` van de Activity en de twee diensten, en in de meldingen. Verandert niets voor het hele proces en niets aan de `WebView`. |
| `res/values/strings.xml`, `res/values-nl/strings.xml` | Alle eigen teksten: Engels (standaard) en Nederlands, met dezelfde namen en plaatshouders. |
| `TurnAlerts.kt` | De melding: de keuze, de toestemming van Android, de dienst die de app actief houdt en de meldingskanalen. |
| `TurnCheck.kt` | De controle op de achtergrond: planning, het verzoek en het uitlezen van het antwoord. |
| `MainActivity.kt` | Start de app en houdt bij of hij in beeld is. |
| `ui/ShellApp.kt` | De indeling, de tabbladen, het menu Meer, de keuzevensters (ook Weergave) en de diagnose. |
| `ui/TablesScreen.kt`, `ui/GamesScreen.kt`, `ui/GameChrome.kt` | De schermen Mijn tafels en Spelen, en de balken rond het bord. |
| `ui/NewGameScreen.kt` | Het scherm Nieuw spel, de lijst met keuzes van een menu en de balk "Terug naar het overzicht". ShellApp stuurt de opdrachten en beoordeelt ze. |
| `ui/Theme.kt` | Kleuren en vormgeving, licht of donker naar de keuze onder Weergave. Het thema wordt alleen in Compose en op het venster toegepast (achtergrond van het venster en de pictogrammen van de systeembalken via `enableEdgeToEdge`), niet op de resources van de Activity: de `WebView` wordt met de Activity gemaakt en geeft sinds Android 13 het thema van die `Context` door aan de pagina (`prefers-color-scheme`). Binnen de eigen schermen meldt de app de nachtstand van Android zoals gekozen, zodat ook de bladen en vensters van Material (die daarmee hun systeembalken kiezen) meegaan. |

De tests staan in `app/src/test/java/app/speeltafel/`: `TurnCheckTest.kt` (de controle op de achtergrond), `StatusBarTest.kt` (wanneer de onderbalk inklapt en waar "naar mijn volgende tafel" staat, ook wanneer die wegblijft), `TableFilterTest.kt` (het filter per spel op Mijn tafels: keuzes, tellen, terugvallen op "Alle"), `TablesViewTest.kt` (welke lijst Mijn tafels toont, wanneer "geen tafels" en wanneer het laadbeeld, wanneer de keuze van het filter vervalt, en het uitlezen van een gelezen lijst uit het bericht van het script), `TableViewTest.kt` (welk deel van de tafel de pagina toont, wat een tik op de avatars, Chat of Logboek vraagt (één ding tegelijk open, in de desktopopmaak en in de telefoonopmaak), en de volgorde van de terugknop), `ChatStateTest.kt` (het uitlezen van chat en logboek uit het bericht van het script), `GamePanelTest.kt` (het uitlezen van de spelpagina uit het bericht van het script), `NewGameTest.kt` (welke weergave de spelpagina krijgt, het beoordelen van opdrachten en wat er na een mislukte opdracht gebeurt), `LanguageTest.kt` (zonder keuze is de app Engels), `DisplayTest.kt` (de schakelaars en keuzes van Weergave: standaardwaarden, een bewaarde stand gaat voor, één wijzigen laat de rest staan, eigen sleutels en teksten; het thema volgt standaard Android, een onbekende bewaarde waarde ook, en licht of donker zoals gekozen) en `StringsTest.kt` (elke tekst staat in beide talen, met dezelfde plaatshouders).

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

## Hulpscript voor de emulator

`tools\emu.ps1` is het vaste hulpmiddel om de app op de emulator te bekijken en te bedienen, bedoeld voor wie (of welke agent) test. Het werkt alleen op `emulator-5554` en stopt als dat toestel niet aan `adb` hangt; een telefoon aan `adb` krijgt nooit iets. `adb.exe` en `emulator.exe` vindt het via `ANDROID_HOME`, `ANDROID_SDK_ROOT` of de standaardmap van de SDK. Eén deelopdracht per aanroep, uitvoer in het Engels, `.\tools\emu.ps1 help` toont alles.

| Deelopdracht | Wat het doet |
|---|---|
| `start` | Start de emulator `Medium_Phone_API_36` met `-no-snapshot-load` als hij nog niet draait, en wacht tot hij is opgestart. |
| `state [-Jobs]` | Draaiing, schermmaat en dichtheid (met of zonder override), doorgestuurde poorten, toestemming voor meldingen, wat vooraan staat, versie en tijd van de laatste installatie. De geplande taken alleen met `-Jobs` (niet tijdens een tijdmeting). |
| `focus` | Staat de app vooraan, en welk venster. |
| `shot <pad.png>` | Schermafbeelding naar een volledig pad buiten de projectmap. |
| `own [-Out <pad>]` | De eigen onderdelen van de app met tekst, beschrijving, aanklikbaar/aangevinkt/geselecteerd en plek. Meldt waar de `WebView` ligt, maar drukt niets daarbinnen af. |
| `tap <x> <y>`, `tapown <tekst>` | Tikken op een eigen, aanklikbaar onderdeel. |
| `swipe <x1> <y1> <x2> <y2> [ms]` | Vegen in een eigen lijst of in Meer. |
| `back` | De terugtoets van het systeem. |
| `tappage`, `swipepage` | Tikken of vegen in de pagina van BGA zelf. Alleen met uitdrukkelijke toestemming van de gebruiker; Claude Code vraagt daar elke keer om. |
| `rotate land\|port\|auto` | Vast liggend, vast staand of automatisch draaien. |
| `display <b>x<h> <dpi>`, `display reset` | Schermmaat en dichtheid instellen (bijvoorbeeld tabletformaat) en terugzetten. |
| `install [apk]` | `install -r` van de debug-versie (of het opgegeven bestand), daarna de app openen. |
| `log [n]`, `crash` | De laatste regels van het eigen logboek (`Speeltafel`), en de regels van de app in het crashlogboek. |
| `wait <s>` | Wachten. |
| `selftest` | Alle controles die niets aanraken, met per controle geslaagd of mislukt. |

Elke tik, veeg en terugtoets controleert eerst dat de app vooraan staat en dat er een seconde lang geen aanraking of toets van iemand anders binnenkomt (`getevent` op alle invoerapparaten). Bij `tap`, `tapown` en `swipe` moet het punt bovendien op een eigen onderdeel van de app liggen en buiten elke `WebView`; dat beslist het script op de opbouw van het scherm (de klasse van het onderdeel), niet op tekst. Omdat de app de knoppen van het spel zelf in zijn eigen statusbalk tekent, weigert het script ook Ongedaan maken en Opnieuw, en elk onderdeel zonder eigen tekst van de app zolang de tabbladen Mijn tafels en Spelen niet in beeld zijn: zo doet het script geen zetten. Een kaart van een tafel of een spel in die lijsten kan wel. Met `-DryRun` (of `-WhatIf`) zegt het script wat het zou doen en doet het niets. Teksten die niet uit de eigen `strings.xml` komen (namen, teksten van BGA, lange nummers) toont het als `<data len=N>`.

Wat het script bewust niet kan: de app of zijn gegevens weghalen, de app geforceerd stoppen, de emulator leegmaken, en tekst typen.

## Uitgangspunten

- Inloggegevens typ je alleen in de pagina's van BGA of van de inlogdienst. De app leest ze niet.
- Het script leest geen tokens of cookies uit de pagina. De controle op de achtergrond stuurt de sessie van de `WebView` mee naar BGA zelf en nergens anders heen.
- De app doet zich niet voor als een andere browser.
- De taalkeuze van de app verandert niets aan wat naar BGA gaat: niet de `WebView`, niet zijn instellingen en niet de taal van het proces.
- De keuze van het thema ook niet: de `WebView` krijgt geen donkere weergave en blijft de nachtstand van Android volgen, zoals ervoor.
- Links buiten BGA openen in de browser.
- De eigen schermen halen alleen afbeeldingen op van de mediaserver van BGA (`x.boardgamearena.net`), zonder cookies.
- De diagnose bevat opbouw en aantallen, geen namen, teksten of nummers van tafels en spelers.
- De pakketnaam is neutraal, omdat een `WebView` die kan meesturen naar de sites die hij laadt.

## Getest en niet getest

Getest op een emulator (Android 16, telefoonformaat, staand en liggend, en tabletformaat):

- Mijn tafels, Spelen en het tafelscherm.
- De balken van het tafelscherm op een echte tafel waar de gebruiker niet aan zet was: staand de bovenbalk met avatars (toen nog met eigen score), de avatars als schakelaar naar de spelerspanelen en terug, Meer met het spelmenu van BGA aan en uit, en de onderbalk in- en uitgeklapt; liggend de ene balk bovenaan met de status in- en uitgeklapt; in tabletformaat de vorm van staand. Alleen gekeken en op de eigen balken getikt, nooit op de knoppen in de balk.
- Chat en Logboek op dezelfde tafel: staand opent en sluit Chat het chatvenster van BGA en Logboek het logboekvenster, met de knop getint zolang het open is; de ronde knoppen van BGA waren uit beeld; de terugknop (pijl en systeem) sloot eerst het venster en verliet daarna de tafel. Liggend (desktopopmaak van BGA) opende en sloot Chat het chatvenster; de balk "Chat at this table" was uit beeld. (Logboek liggend: zie het punt over de rechterkolom hieronder.) Op een smal scherm (360 dp breed) bleef de titel leesbaar, met drie spelers. Er is niets in de chat getypt of verstuurd.
- Na het verbergen van de ronde knoppen ook bij een open venster (zelfde tafel, niet aan zet): staand waren met Chat of Logboek open geen ronde knoppen of pijltje van BGA meer in beeld, het venster stond op dezelfde plek als ervoor; openen en sluiten met de eigen knop, sluiten met de systeemterugtoets, en direct van Chat naar Logboek werkten. Liggend (desktopopmaak) bleef de balk "Chat at this table" uit beeld met de chat open en dicht.
- De rechterkolom in de desktopopmaak, op een echte tafel waar de gebruiker niet aan zet was (Civolution, 2 spelers), venster 980 CSS-px breed. Liggend stond alleen het bord in beeld, over de volle breedte; Diagnose (`layoutInFrames`) gaf `#left-side-wrapper` 980 breed (`flex 1 1 auto`), `#right-side` 240 breed (die breedte en `flex 0 0 auto` komen van BGA) met `position: absolute` en hoogte 0, en één verstuurde `resize`; het spel deelde zijn bord opnieuw in over de volle breedte. Een tik op de avatars toonde de spelerspanelen in het midden in plaats van het bord, een tweede tik het bord; Logboek toonde het logboek over de volle breedte en een tweede tik het bord; Chat opende en sloot het chatvenster. Met één ding tegelijk open: van de panelen naar Logboek, van Chat naar Logboek, van het logboek naar Chat (het bord kwam terug met het venster erover), van Chat naar de avatars en van de panelen naar Chat; steeds was alleen de knop van wat open stond getint. De terugknop: systeemterug sloot het logboek, de pijl sloot de panelen, en vanaf het bord verliet terug de tafel. Dat terug eerst de chat sluit en dan het logboek, is gezien met een eerdere bouw waarin chat en logboek liggend nog tegelijk open konden; in de laatste bouw kan dat liggend niet meer. Liggend met het logboek in beeld naar staand gedraaid: het bord kwam terug, niets getint. "Originele weergave" liggend aan: de kolom van BGA stond weer naast het bord; weer uit: alleen het bord over de volle breedte. Een tweede tafel van een ander spel (The Castles of Burgundy) liggend: ook alleen het bord over de volle breedte, dezelfde maten in Diagnose en één `resize`. Staand, liggend en in tabletformaat (1600x2560 bij 320 dpi, staand, alleen bekeken) stond er geen getal meer naast de avatars; het rijtje avatars heet voor schermlezers nu "Spelers" ("Players"). Alleen op de eigen balken, Meer en Diagnose getikt; niets in de chat getypt.
- Eén ding tegelijk open in de telefoonopmaak, staand op het telefoonformaat, op een echte tafel waar de gebruiker niet aan zet was (Civolution, 2 spelers). Met de chat open sloot Logboek de chat en opende het logboekvenster; met het logboek open sloot een tik op de avatars het logboek en toonde de panelen; met de panelen in beeld haalde Chat de panelen weg en opende het chatvenster over het bord. Steeds was alleen de knop van wat open stond getint. Elke knop opende en sloot zijn eigen deel bij twee tikken. De terugknop: systeemterug sloot de chat, de pijl sloot de panelen en het logboek, en vanaf het bord verliet de pijl de tafel (op een tweede keer ook systeemterug). Liggend (desktopopmaak) op dezelfde tafel bleef het zoals het was: Chat, dan Logboek, dan de avatars, steeds één getint; systeemterug sloot de panelen. Alleen op de eigen kop getikt; niets in de chat getypt.
- De knop van BGA naast de statustekst op een tafel waar de gebruiker niet aan zet was en er geen tafel onder "Jij bent aan zet" stond. BGA bood daar de variant met tekst aan, die terugleidt naar de lijst; de telling `number_of_tb_table_its_your_turn` was 0 en de brug meldde "alleen terug naar de lijst". Een tafel van een ander spel had dezelfde opbouw, telling 0 en hetzelfde oordeel; staand alleen de statusregel (liggend daar niet bekeken). Staand en liggend stond er geen pijl in de ingeklapte balk en uitgeklapt geen knop; zonder hulpknoppen van BGA was het alleen de statusregel zonder pijltje om uit te klappen, met de hulpknop "speelt niet" was de balk inklapbaar zoals ervoor (liggend uit- en weer ingeklapt, staand uitgeklapt). Alleen gekeken; de knop van BGA is niet aangetikt.
- Mijn tafels zonder zichtbaar herladen, op de echte pagina met drie tafels van twee spellen, gekeken met een reeks schermafbeeldingen kort na elkaar en het logboek van de app:
  - De start van de app (na installatie en na een herstart van de emulator): het beginscherm, dan de lege kaartvormen onder het dunne balkje, daarna de lijst; geen "geen lopende tafels".
  - Vernieuwen, teruggaan van een tafel met de pijl van de app en met de systeemterugtoets: vanaf het eerste beeld na de tik stond de lijst die de app al had, met alleen het dunne balkje, tot de nieuwe lijst er was; geen leeg scherm en geen laadbeeld.
  - Wisselen naar Spelen en terug naar Mijn tafels: de lijst stond er meteen, zonder balkje. Spelen laadt niets, dus de pagina met tafels bleef eronder staan en werd niet opnieuw gelezen.
  - Het filter op één spel, dan een tafel openen en teruggaan: de keuze bleef staan en de lijst bleef gefilterd, ook tijdens het opnieuw lezen.
  - Het logboek toonde elke keer dezelfde volgorde: eerst `data=-1` (de gegevens nog niet gelezen), dan `data=3 sections=0`, dan `data=3 sections=4 cards=0` (de koppen zonder tafels: precies de lege tussenstand van vroeger), alle `ready=false`; daarna `cards=3 parsed=3 missing=0 extra=0`, eerst nog `ready=false` en een halve seconde later `ready=true`, ongeveer 2 tot 2,5 seconden na teruggaan of vernieuwen. Op deze pagina komen de gegevens dus overeen met de kaarten (geen `missing` of `extra`) en waren de gegevens er vóór de koppen.
  - Vóór de halve seconde extra was in één reeks (systeemterugtoets) één beeld te zien waarin de kaarten de regel onder de voortgangsbalk misten en de lijst dus lager was; met die halve seconde is dat in vier reeksen niet meer gezien. Kort na `ready=true` komt soms nog een tweede gelezen lijst met een kleine wijziging; in de beelden veranderde daarbij niets zichtbaars.
  - Van de regels voor "klaar" is alleen "een kaart voor elke tafel in de gegevens" in werking gezien, en "niet klaar" bij koppen zonder kaarten.
- Het filter per spel op Mijn tafels, met tafels van twee spellen: een spel kiezen, het andere spel, terug naar "Alle"; de keuze bleef staan na draaien naar liggend en terug, na vernieuwen van de pagina en na een tafel openen en teruggaan. De tekst "Alle" in het Nederlands.
- Meldingen van BGA als eigen kaart, en het vanzelf beantwoorden van "Stay connected?".
- Het inlogvenster voor de vijf inlogdiensten, tot aan de inlogpagina van de dienst.
- De melding op de manier "Direct", met een nagebootst teken in de paginatitel.
- "Af en toe controleren": wisselen tussen tussenpozen, uitzetten, de app opnieuw openen, en controles met de app dicht. Bij 5 minuten kwamen de controles op 4m59 tot 5m01, met het scherm aan, op batterij en de app kort daarvoor gebruikt.
- De taal (emulator met Android op Engels): na installatie zonder keuze Engels op Mijn tafels, de kop van een tafel, Meer op een tafel en het keuzevenster voor de taal; wisselen naar Nederlands en terug, op Mijn tafels en op een open tafel. In beide talen Mijn tafels, Spelen, Meer, het keuzevenster voor de manier van melden, de diagnose en de kop van een tafel (ook de beschrijvingen voor schermlezers), en de namen van de meldingskanalen. De taal bleef staan na een koude start, het laden van een pagina, het openen van een tafel en draaien naar liggend en terug. Wisselen op een open tafel laadt die tafel opnieuw; hij bleef open en ingelogd. De pagina van BGA bleef in dezelfde taal als ervoor.

- Het scherm Nieuw spel, alleen bekeken: The Castles of Burgundy (gespeeld, startpaneel) en Ark Nova (nooit gespeeld, Leren en Spelen), staand en liggend. De waarden zijn vergeleken met eerdere schermafbeeldingen van dezelfde pagina en met wat Diagnose onder `panelRead` telt (niet naast elkaar met de levende pagina, want in de pagina zelf scrollen mocht niet): soort, spelvorm, spelers met één vrije plaats, snelheid op het derde vakje met opschrift en duur, schakelaar "Maakt niet uit" uit, de drie opties met groep, beschrijving, vinkje en hun schakelaars, het hartje. Het aantal wachtende tafels wisselt (2 in de app, 3 op de oudere afbeelding). De app toont alle merkjes van de pagina; de pagina zelf laat er op een telefoon maar één regel van zien. Ark Nova toonde Premium één keer (de catalogus; het gelijke merkje van de pagina valt weg). "Meer over dit spel" toonde de pagina zonder de vaste kop, de chatknop en de witruimte van BGA, en de terugbalk en de systeemterugtoets brachten het overzicht terug op dezelfde scrollplek. Terug naar Spelen hield filter en scrollplek. Alleen op de eigen balken, "Meer over dit spel" en de terugbalk getikt, en in de eigen lijst gescrold.
- Meer → Weergave, staand op het telefoonformaat, met drie tafels: zonder eerdere keuze stond "Spelers tonen bij tafels" aan en zag Mijn tafels eruit als ervoor. Uitzetten (tik op de tekst van de regel) haalde meteen, nog achter het venster, onder elke kaart de rij met avatars en namen en de lijn erboven weg; de kaarten werden lager, zonder lege ruimte. Na wisselen naar Nederlands (het scherm wordt dan opnieuw opgebouwd en leest de instellingen opnieuw) stond hij nog uit; aanzetten (tik op de schakelaar zelf) bracht de rijen terug. Het venster en de regel in Meer in het Engels en het Nederlands; sluiten met Sluiten en met de systeemterugtoets.
- Het thema onder Meer → Weergave, staand op het telefoonformaat: Donker en Licht met Android op licht, en Licht en Donker met Android op donker (`cmd uimode night yes`/`no`). In elk van de vier standen Mijn tafels, Spelen, het blad Meer, het venster Weergave, het keuzevenster voor de taal en op een tafel de eigen kop en onderbalk (deels in het Nederlands, deels in het Engels); de pictogrammen van de status- en navigatiebalk waren steeds leesbaar (donker op licht, licht op donker; boven een open venster licht op het grijze scherm erachter). Wisselen gebeurde meteen, ook met een tafel open; die tafel werd daarbij niet opnieuw geladen (geen nieuwe pagina in het logboek van de app, het bord bleef op dezelfde plek). De pagina van de tafel (Civolution) zag er bij Licht en Donker hetzelfde uit, met Android op licht en met Android op donker. Met "Standaard van het systeem" en een tafel open volgde de app Android van donker naar licht en terug, zonder de tafel opnieuw te laden. Na een taalwissel naar Nederlands bleef de keuze staan; het venster en de keuzes in het Nederlands ("Thema", "Standaard van het systeem", "Licht", "Donker") en het Engels. De schakelaar "Spelers tonen bij tafels" werkte in het donkere thema nog (uit en weer aan).
- Mijn tafels liggend (telefoonformaat, draaiing vast liggend), met het doorschuiven van de pagina: bij een koude start liggend, na teruggaan van een tafel liggend en na Vernieuwen liggend stond steeds de volledige lijst (drie tafels, twee spellen, filter compleet). Het logboek van de app gaf telkens eerst `cards=0 missing=3` of `cards=1 missing=2`, dan na één keer doorschuiven `cards=3 missing=0 scrolls=1` en `ready=true`, ongeveer 2 tot 3 seconden na het laden. Zonder het doorschuiven (dezelfde koude start, een eerdere bouw) bleef het bij 4 koppen en 0 kaarten, en toonde de app na 8 seconden de pagina van BGA. Staand na teruggaan van een tafel was doorschuiven niet nodig (`scrolls=0`), de lijst kwam als voorheen.
- De diagnose als lijst van regels: vier keer achter elkaar geopend op Mijn tafels (drie keer in het Nederlands, één keer in het Engels), telkens snel verticaal gescrold, zonder "isn't responding" en zonder crash. De hele lijst schoof samen opzij. Een regel selecteren gaf de keuzes Kopiëren en Alles selecteren; de selectie uit beeld scrollen en terug gaf geen crash (het menutje van de selectie bleef intussen op zijn plek staan). Op Kopiëren in de bovenbalk getikt, zonder fout.

Niet getest of niet bewezen:

- Alle bedieningen van Nieuw spel die de pagina veranderen: de menu's (en hoe een open menu van BGA eruitziet, dus of de keuzes te lezen zijn), de schakelaars en vinkjes, de snelheid, het uitklappen van de wachtende tafels en Meedoen, Start, Leren, Spelen en het hartje. Ook het tonen van de pagina na een mislukte opdracht, het laadteken (de pagina was steeds te snel), en het terugvallen op de pagina bij een onbekende toestand zijn alleen met tests gedekt. Of de voettekst van BGA weg is, is niet in beeld geweest (de pagina is niet tot onderaan gescrold).
- Nieuw spel in tabletformaat en in het Nederlands.
- Weergave: of de keuze een koude start van de app overleeft (alleen het opnieuw opbouwen bij een taalwissel is gezien), liggend en in tabletformaat (meer kolommen kaarten), en een tafel zonder spelers.
- De diagnose: wat er op het klembord komt na Kopiëren (niet uitgelezen), een rapport met een regel van meer dan 300 tekens (het afbreken is niet in beeld geweest), de diagnose op een tafel of de spelpagina, en of de eerdere "isn't responding" echt door het tekenen van het rapport kwam: die is nooit opnieuw opgewekt, ook niet met de oude versie.

- Een echte melding uit een controle op de achtergrond. Het herkennen van een wachtende tafel is alleen met tests op nagemaakte pagina's gedekt.
- De tussenpoos van 10 minuten in de tijd; alleen de planning is teruggelezen.
- Een telefoon die met het scherm uit ligt, een herstart van de telefoon, en het stoppen na uitloggen.
- Een volledige inlogronde via een inlogdienst na de laatste aanpassing van het inlogvenster.
- Een echte beurtwissel bij de manier "Direct".
- De balken van het tafelscherm tijdens de eigen beurt (knoppen van het spel, ongedaan maken), met meer dan vier spelers, als toeschouwer, en in de telefoonopmaak van BGA op een liggend scherm. Er was geen tafel in die toestand.
- "Naar mijn volgende tafel" als er echt een andere tafel op je wacht: nooit gezien, want er stond geen tafel onder "Jij bent aan zet". Dat de telling dan boven 0 staat en BGA dezelfde knop met een andere tekst toont, is een vermoeden; het tonen als pijl en knop is alleen met tests gedekt. Ook de variant zonder tekst (`go_to_next_table_active_player`, als je zelf aan zet bent) is nooit in beeld geweest; die toont de app altijd, omdat niet vast te stellen is waar hij heen leidt. Het aantikken van de knop is niet getest.
- Of de telling `number_of_tb_table_its_your_turn` bijgewerkt wordt terwijl de tafel open staat. Geen functie van de pagina zet hem; vermoedelijk komt hij alleen mee bij het laden. Wordt een andere tafel aan jou gegeven terwijl je kijkt, dan blijft de knop dus mogelijk weg tot de tafel opnieuw laadt (de tekst van BGA zelf blijft dan ook staan). De app kijkt daarom ook naar de eigen lijst met tafels van de tafelpagina (`globalUserInfos.table_infos`); wacht daar een andere tafel dan de open tafel, dan verbergt hij niets (de open tafel telt niet mee, want die lijst kan van vóór je eigen zet zijn). Deze controle is nooit in werking gezien. Ook of die lijst actueel blijft, is niet nagegaan.
- Het filter per spel met meer spellen dan in de breedte past (het schuiven van de rij en het terugschuiven naar een gekozen spel), met een tafel zonder naam van het spel, en het terugvallen op "Alle" als een spel geen tafels meer heeft (alleen met tests gedekt). De rij in tabletformaat; alleen staand en liggend op het telefoonformaat bekeken. Het meteen terugvallen op "Alle" nadat de wachttijd van vijf seconden is weggehaald, is niet op de emulator bekeken.
- Mijn tafels, niet bekeken: dat de scrollplek blijft (de drie tafels passen op één scherm), dat na een eigen zet alleen die tafel verschuift (er is geen zet gedaan), terugkeren naar het tabblad als de pagina met tafels niet meer geladen is (bijvoorbeeld na de startpagina van BGA), de lege lijst ("klaar en echt leeg", er waren tafels), het terugvallen na 3 seconden als gegevens en kaarten verschillen, het blijven "klaar" van een open pagina als een tafel afloopt, de pagina van BGA na 8 seconden als de tafels niet getekend worden, en het tabletformaat.
- De rechterkolom in de desktopopmaak: met meer dan twee spelers, als toeschouwer, tijdens de eigen beurt (een stuk dat naar of van een spelerspaneel beweegt terwijl de kolom uit beeld is, gaat dan naar of van een onzichtbare plek rechtsboven), met spellen die hun bord anders op de breedte inpassen, en in tabletformaat liggend (de desktopopmaak op een tablet). Of de panelen in het midden in hun eigen breedte (240 CSS-px) goed genoeg zijn, of beter breder kunnen, is een keuze die nog open staat. In het logboek over de volle breedte liep de balk "Replay last moves" tot tegen de rechterrand. Draaien gebeurde met de draaiing vast; of BGA de pagina bij draaien herlaadt of alleen van opmaak wisselt, is niet uitgelezen.
- Het doorschuiven van Mijn tafels liggend met een tafel onder "Jij bent aan zet" (zo werd het gebrek eerder gezien: alleen die tafel, 1 kaart in 4 secties). Bij de test stond er geen tafel onder "Jij bent aan zet". Ook niet gezien: een tafel in de gegevens die na twee keer doorschuiven nog geen kaart heeft (dan neemt de app de lijst na 3 seconden toch over, zoals voorheen), meer tafels dan in twee keer doorschuiven passen, het tabletformaat liggend, en het doorschuiven terwijl de pagina van BGA zelf in beeld is (na de 8 seconden); dan schuift de pagina zichtbaar mee.
- Het thema: liggend en in tabletformaat, de keuze na een koude start, de diagnose en het scherm Nieuw spel in het donkere thema, en een pagina van BGA die zelf licht of donker volgt (de bekeken tafel heeft een eigen vaste opmaak). Het blad Meer heeft in het lichte thema een lila tint in de greep en de onderrand, en de vakjes van de snelheid op Nieuw spel (alleen licht bekeken) ook; die kleur staat niet in het eigen kleurenschema en was er al vóór de themakeuze.
- Of de ronde knop van BGA in de desktopopmaak bij een open venster zelf al verborgen is of door de app: de balk was in beide gevallen uit beeld, de opbouw is niet uitgelezen.
- De teller voor nieuwe chatberichten op de chatknop: er kwam geen nieuw bericht binnen. Dat BGA die teller met een getal toont, is een vermoeden.
- Staand: de terugknop als de chat toch over de panelen staat (bijvoorbeeld in de pagina zelf geopend); via de eigen knoppen kan dat niet meer, alleen met een test gedekt. Eén ding tegelijk open in tabletformaat en in de telefoonopmaak op een liggend scherm.
- Chat en Logboek met vier of meer spelers op een smal scherm, als toeschouwer, in tabletformaat, en of het toetsenbord opkomt als de chat opent (op de emulator kwam het niet op).
- De taal: Engels op een toestel dat op Nederlands staat (alleen met een test gedekt; de taal van de emulator is niet veranderd), de vaste melding van "Direct" in de nieuwe taal (de emulator stond op "Af en toe controleren"), een echte melding als je aan zet bent in het Nederlands, en wisselen terwijl het inlogvenster of een venster van BGA open staat. De twee diensten (de vaste melding en de controle op de achtergrond) hebben sinds de taalkeuze nog niet gedraaid. De labels voor schermlezers bij het tikken (chat openen en sluiten en dergelijke) zijn niet nagekeken, alleen de beschrijvingen. Kleine teksten van Material zelf (bijvoorbeeld de beschrijving van de greep van het blad Meer) volgen de taal ook, maar zijn niet nagekeken.
- Alles op een echt toestel: de app is op een Samsung met Android 17 geïnstalleerd, maar daar niet doorgemeten.

## Als BGA iets verandert

De app herkent de pagina's aan deze onderdelen. Verandert BGA ze, dan is dit de plek om te kijken (`bridge.js` en `shell.css`):

- De tafelpagina `/tableview?table=...` met het spel in het frame `#gameIframe`.
- De objecten `gameui` en `globalUserInfos` (met `table_infos` en `game_list`).
- De klassen `mobile_version`, `desktop_version`, `logged_user` en `not_logged_user` op `body`.
- `#page-title`, `#pagemaintitletext`, `#generalactions`, `#right-side`, `#topbar`.
- De chatvensters van BGA onderaan de tafel: `#chatbardock` met `#chatwindow_table_<tafel>` (klasse `chatwindowtype_table`) en `#chatwindow_tablelog_<tafel>` (`chatwindowtype_tablelog`), ingeklapt met de klasse `collapsed`, open met `expanded`. Het ingeklapte deel `.chatwindowcollapsed` van die twee vensters gaat in beide toestanden uit beeld (met `visibility`, zodat het zijn plek houdt en de app er nog op kan drukken). De app drukt op `#chatwindowcollapsed_...` om te openen en op de titelbalk `#chatwindowlogstitlebar_...` om te sluiten (of `#chatwindowcollapse_...` als dat te zien is), en herkent "open" aan `#chatwindowexpanded_...` dat getoond wordt. De tellers `#chatMindownewmsgcount_...` en `#chatwindownewmsgcount_...`. In de desktopopmaak het logboek `#logs_wrap` in de rechterkolom (zie hieronder).
- De opbouw van een tafel: `#leftright_page_wrapper`, in de desktopopmaak een flex-rij van `#left-side-wrapper` (het bord) en `#right-side`, met daarin `#right-side-first-part` (de spelerspanelen) en `#right-side-second-part` met `#logs_wrap` (het logboek). In de telefoonopmaak krijgt `#right-side` geen hoogte, behalve met de klasse `spt-panels` (dan gaat `#left-side-wrapper` uit beeld). In de desktopopmaak gaat `#right-side` uit de rij (`position: absolute`, hoogte 0, onzichtbaar) en krijgt `#left-side-wrapper` de breedte; met `spt-panels` of `spt-logview` verdwijnt `#left-side-wrapper` en blijft van de kolom alleen dat deel in beeld. De app biedt Logboek in de desktopopmaak aan zolang `#logs_wrap` in `#right-side` staat en BGA het niet zelf met `display: none` verbergt. Wordt het bord weer getoond of verandert zijn breedte, dan stuurt het script een `resize` naar het venster. Diagnose toont onder `layout` en `layoutInFrames` de plek, maat en CSS-waarden van deze delen, de weergave en het aantal verstuurde `resize`-gebeurtenissen.
- `.bga-table-list-item` voor de tafels en `.bga-toast-holder .bga-toast` voor meldingen.
- Het driehoekje dat BGA in de paginatitel zet als er een tafel op je wacht.
- Het adres `/account/oauth2/callback.html` waar een inlogdienst naar terugkeert.
- De pagina `/gameinprogress`, waar de controle op de achtergrond `table_infos` uit haalt. Op die pagina telt het script ook de tafels in `globalUserInfos.table_infos.tables` om te zien of de lijst klaar is, en de koppen `[id^="section-"]`. Verdwijnt die telling, dan neemt de app een lijst pas over als de aantallen 3 seconden stil blijven staan. BGA tekent de kaarten pas als hun plek in beeld komt; het script schuift de pagina daarvoor door met `window.scrollTo` op het document. Schuift BGA de lijst later in een eigen kader, of tekent het pas bij iets anders dan in beeld komen, dan blijven liggend kaarten weg en neemt de app de lijst pas na twee keer doorschuiven en 3 seconden stilstand over.
- De knop "naar mijn volgende tafel" in de statusbalk: `#gotonexttable_wrap` met twee links, `#go_to_next_table_inactive_player` (met tekst in `#go_to_next_player_label` en een pijltje; getoond als je niet aan zet bent) en `#go_to_next_table_active_player` (alleen een pijltje; als je zelf aan zet bent). Beide wijzen naar `/play` (met `from`, de tweede ook met `dontplay`); het adres zegt dus niet of er een volgende tafel is. Dat leest de app uit `gameui.number_of_tb_table_its_your_turn`, de telling waarmee BGA ook zijn eigen tekst kiest: bij de eerste link en 0 leidt hij alleen terug naar de lijst en verbergt de app hem. Verdwijnt die telling of verandert de opbouw, dan toont de app de knop weer zoals BGA hem aanbiedt. De diagnose toont onder `next` en `nextInFrames` de links (getoond, met of zonder tekst, vorm van het adres), de tellingen en het oordeel.

- De spelpagina `/gamepanel?game=...`: `.bga-game-panel` met de toestand in de klasse `bga-game-panel--status-initial` (nooit gespeeld) of `--status-quick-play` (startpaneel). Daarin `.panel-block--buttons` met `__learn`, `__play`, `__status-select` (soort), het menu met `.bga-game-mode-dropdown__option-selected` (spelvorm) en `__action-button` (Start); `.bga-dropdown`, `.bga-dropdown-button`, `.bga-dropdown-button-value`; `.bga-panel-table-configuration` met `__player-row`, `.bga-lobby-player-slots` en `.bga-lobby-player-slot--type-player`/`--type-free`; `.bga-lobby-speed-selector` met `__segment` en `__slider`; `.bga-toggle` (aan met `bga-toggle--on`, tikken op `.bga-toggle--wrap`); `.bga-game-option-form` met `.bga-game-option-item-choice__selector`, `.bga-game-option-item-bool` (`.bga-checkbox`) en `.bga-game-option-messages__option-description`; `.bga-collapse-icon`; `.bga-panel-table-status` met `.bga-page-section__title` en `.bga-table-list-item`; `.bga-filter-tag` (merkjes); `.bga-button-holder` met `.bga-button-plus` (het hartje is de andere knop daarin); `.bga-game-panel__content-wrapper` (alles onder het paneel, voor "Meer over dit spel"). Alle ankers staan op één plek in `bridge.js` (`PANEL`). De groep en beschrijving van een optie zitten tot zes lagen boven de knop (op de echte pagina twee extra omhullende lagen). Hoe een open menu eruitziet is nog niet gezien: `PANEL.menuList` en `PANEL.menuItem` zijn gokken; Diagnose toont onder `panelRead` wat de app las (`found`, `counts`, `flags`, `optionChain`, `menuCandidates`, `last`).
- Op de spelpagina verbergt `shell.css` `#menubar-holder` (de vaste kop), `#overall-footer`, `#overall-footer-spacer`, de ingeklapte algemene chat `#chatbardock .chatwindowtype_general.collapsed` (de zwevende chatknop) en de ruimte bovenaan in `#overall-content`, met de klasse `spt-gamepanel` op `html`.

Wat je dan meestal ziet: een leeg eigen scherm, of de balk van BGA in plaats van de eigen knoppen. Vindt de app de chat of het logboek niet meer, dan verdwijnt die knop uit de kop en staan de knoppen van BGA zelf weer op het bord. Verandert BGA de opbouw van de rechterkolom, dan kan liggend het bord smal blijven, de kolom weer naast het bord staan of een tik op de avatars of Logboek een lege pagina tonen. Onder Meer → Diagnose staat wat het script op de huidige pagina herkent. Met "Originele weergave" blijft de app bruikbaar zolang een aanpassing niet werkt.

## Open punten

- Een ondertekende release-versie.
- Nieuw spel: de bedieningen op een echte pagina proberen, de ankers van een open menu vastleggen (`PANEL.menuList`), en de delen die werken in `PANEL_PROVEN` zetten. Wat er na Start gebeurt (zoeken naar spelers, een tafel die wacht) heeft nog geen eigen scherm.
- Het logboek en de chat van een tafel als eigen scherm; nu openen de knoppen de vensters van BGA zelf.
- Een melding die meteen de juiste tafel opent.
- Inzoomen op alleen het bord.
- "Stay connected?" herkennen in andere talen dan Engels.
- Diagnose uit het hoofdmenu halen.
