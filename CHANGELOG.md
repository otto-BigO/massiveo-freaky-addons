# Changelog

Older releases are on the GitHub releases page.

## 5.1.0

### Nyt

- **Auto Armour er tilbage.** Én tast tager rustningen på, samme tast tager den af.
  Ingen tast er valgt fra start. Brug den på eget ansvar, og spam den ikke.
- **Venner.** Én liste til Aim Assist, ESP og navneskilte, og et vindue hvor du ser
  dem i 3D. Du kan også tilføje en ven med ikonet i Spiller Info.
- **Big Items.** Hoveder, diamantblokke, enchanted rustning og sværd på jorden bliver
  tegnet større. Du kan selv vælge flere ting.
- **Spiller Logger:** figuren viser livet, da spilleren loggede af. Shift + højreklik
  åbner Spiller Info, Aim Assist kan låse på den, og der er en lyd når de er tilbage.
- **Spiller Info:** cellens blok og et hoved ved hvert medlem.
- **Mine celler:** en kant om døren på din egen celle.
- **Private beskeder i bobler**, med afsenderens hoved. Klik for at svare.
- **Theme Studio**, et addon for sig selv: byg dit eget udseende til mod'et og spillet.
  Hent det under Udseende, hvis du vil have det.

### Ændret

- **Auto Mine** bevæger sig mere som et menneske, og ser når minen bliver nulstillet.
- **Auto Mine** smider gamle hakker ud ved købsskiltet. Det samme gælder skrald, når
  minen ingen Skraldespand har.
- **Auto Crate** henter selv flere af samme disc eller legend key fra tasken, og stopper
  når der ikke er flere.
- **Farm Bot** kan passe flere celler.
- **Aim Assist** har block-hit og ujævne klik, og rammer aldrig dine venner.

### Rettet

- **Kill effekter** kommer ikke længere, når en spiller går gennem en portal.
- **Rustnings-ikonerne** virker: alle 58 bliver vist, før var det kun 2.

## 5.0.3

### Nyt

- **Besked når en bot stopper.** Er du tabbet ud, kommer der en besked på
  skrivebordet og en lyd.
- **Bot-HUD.** En boks på skærmen med de bots der kører, hvor længe, og hvad de laver.
- **Kapper på ESP-figuren**, og rustnings-ikoner over hjerterne.

### Ændret

- **Auto Mine er hurtigere.** Den sigter på den side der vender mod næste blok, og
  venter ikke mellem blokkene: 261 blokke på 4 minutter mod 249 før i testminen.
- **Auto Mine på stigen.** Lige op og over kanten, og ned uden at miste hjerter.
- **ESP med mange spillere.** Figur, omrids og glow kører nu med 121 FPS mod 14 før
  med 200 spillere i testen.
- **Aim Assist:** W-tap venter på serverens svar.
- **Vis mig for andre** er slået til fra start.

### Rettet

- **Hakken smides ud.** Når Auto Mine køber en ny hakke, ryger den gamle ud.
- **Freecam:** dine egne taster stopper ikke længere botten.
- **LabyMods voicechat-ikoner** bliver på navneskiltet når ESP er slået til.

## 5.0.2

### Nyt

- **Tab ud mens bots kører.** Pausemenuen kommer ikke op, når du tabber ud, mens
  Auto Mine, Farm Bot, Auto Fish, Auto Crate, Anti AFK, Celle Buyer, Auto Følg
  eller Gå til celle kører. Esc virker som normalt.
- **Vælg hvad Auto Mine smider ud.** Ny række "Smides ud" under Skraldespand.
  Samme liste som Auto Drop.

## 5.0.1

### Nyt

- **GitHub-knap.** Et lille GitHub-ikon øverst til højre i menuen åbner moddens side.
- **Farm Bot samler op.** Når der ikke er mere at høste, går den hen over det der
  ligger på jorden. Den sniger, så den ikke falder i vandet.
- **Farm Bot spiser selv**, ligesom Auto Mine.
- **Bots under Freecam.** Ny indstilling under Freecam: Auto Mine og de andre går
  videre mens kameraet flyver. Dine egne taster flytter kun kameraet.
- **Fjern et valg i Auto Mine.** Et x ved Område, Hakke-skilt, Skraldespand og
  Jern-sted. Erstatter knappen Ryd område.
- **Minen uden skraldespand.** Har minen ingen, smider Auto Mine skraldet på jorden
  i stedet for at gå efter en.

### Ændret

- **Aim Assist: Aldrig venner.** Bande er væk. Du skriver dine venner ind lige under
  knappen, og ESP bruger samme liste (fanen hedder nu Venner).
- **Auto Mine tegner som Celle Scanner.** Den sorte kant under stregerne er væk.
- **Kister** ligger under Skærm.
- **Reach-cirklen** bliver på jorden når du hopper, i stedet for at forsvinde.

### Rettet

- **Farm Bot høster kun i din egen celle.** Hvede bag væggen i cellen ved siden af
  røres ikke, heller ikke gennem en åben dør.
- **Farm Bot bruger ægte input.** Den klikker kun på det sigtekornet er på, med
  frøene i hånden, ligesom Auto Mine.
- **Farm Bot planter igen** også når jorden ligger et stykke væk bag anden hvede.

### Fjernet

- "Samme hold er bande", som ikke gjorde noget, og `/celler bandedump`.

## 5.0.0

Auto Mine er blevet klogere på huller og får nu alt sit jern med, det den
tegner i verden har fået nye farver, og pathfinderen som Auto Mine, Gå til celle
og Auto-Følg deler er skrevet om indeni. Botterne bliver nu prøvet af i det rigtige spil
før en udgivelse: tallene herunder er målt der, gammel kode mod ny på de samme
baner.

### Ét vindue

- **Alt ligger i ét vindue.** Automatik, Celler, Spillere og Skærm i toppen,
  listen med Til og Fra til venstre, indstillingerne til højre. Før var det 33
  skærme bag hinanden. Alle celle-skærmene er nu faner under Celle Scanner, og
  ESP og navneskilte er faner under ESP. B åbner det, og det husker hvor du var.
- **Søg** finder også indstillinger: skriv "staff", og du lander på den rigtige
  fane.
- **Roligt udseende.** Mørkt, med én dæmpet farve som du vælger mellem fire af
  (Skifer, Salvie, Rav, Rosa). Regnbue, neon og partikler i menuen er væk, også
  på de celler Celle Buyer holder øje med.
- **Dansk og engelsk.** Skift under tandhjulet: vinduet, chatten og boksene på
  skærmen følger med det samme. Søg finder ting på begge sprog.
- **Lettere at læse.** Lysere tekst, en tynd linje under hver indstilling, og
  teksten kan være lille, normal eller stor.
- **Små bevægelser.** Vinduet glider op, linjen under fanen følger med, siderne toner
  ind, og knapper svarer når du trykker. Kan slås fra under tandhjulet: Animationer.
- **Mindre tekst.** Advarslen om egen risiko kommer én gang.
- **Opdatering, beskeder og udseende** ligger under tandhjulet.
- **Fjernet:** Troll Lyde, Iron door lyde, Flip Case, Last hit og
  Prisguide. Hjemmesiden kræver login til priserne nu, så den kunne ikke hente dem.
- Størrelsen du giver Rustning, Item Log og PvP Mine i HUD-editoren virker nu.

### Nyt

- **Gå til celle og Auto Følg stopper når du åbner en menu** eller når en
  anden spiller slår dig. Begge kan slås fra under Auto Følg. Slået fra venter
  den som før, til menuen er lukket. Startes turen inde fra modets menu, stopper
  den først ved den næste menu.
- **Auto Følg er hurtigere.** Den går lige mod spilleren når der er frit, og
  regner kun ruten om når de har flyttet sig et par blokke. Før gik den efter
  et punkt ved siden af dem, som flyttede sig hver gang de drejede hovedet, og
  hver gang blev ruten regnet forfra. Den stopper 2 blokke fra dem og går
  igen når de er 3 væk, og den drejer hurtigere.
- **Hjerter over hovedet.** Hjerter over andre spillere med spillets egne hjerter,
  som din egen livsbar: halve hjerter, gyldne for absorption, grønne og sorte
  for gift og wither, rammerne blinker når de bliver ramt, og det de lige har
  mistet står hvidt et sekund. Over fire rækker bliver det ét hjerte og et tal.
  Afstand, tal og gennem vægge kan vælges. Erstatter den gamle Liv-streg i ESP.
  Hjerterne sidder lige over navnet, og serverens egen livslinje skjules så
  længe de er slået til.
- **Navneskilte på deres normale plads.** Navnene tegnes nu dér hvor spillet
  tegner dem og til sidst, så andre spillere og dyr ikke dækker dem, og navnet
  står kun én gang, i samme størrelse og stil som spillets eget. **Vis altid
  navneskilt** viser navnet som normalt, også når de sniger. **Nem at læse**
  gør baggrunden lidt mørkere. Butiks-NPC'er får hverken hjerter eller ESP-navn.
- **Flyt boksene fra menuen.** Hold på en boks på skærmen, som Celle Scanner,
  mens menuen er åben: menuen toner ud, boksen følger musen med sit navn over
  sig og lægger sig ved kanter og midten, og når du slipper toner menuen ind
  igen.
- **Private beskeder.** En besked til dig kommer som en boble. Klik på den
  (tryk T først, hvis du spiller) og en lille boks åbner med samtalen og en
  linje at svare på. Kan slås fra under Beskeder.
- **Menuen i fokus.** Chat og scoreboard skjules mens menuen er åben, og en
  liste til højre viser hvad der er slået til. Begge kan slås fra under
  Udseende. Scoreboardet skjules også når LabyMod tegner det. Menuen er nu
  lille med 80% baggrund fra start.
- **Hurtigere at finde rundt.** Klik på en ting i listen over hvad der er slået
  til, og den åbner i menuen. Søgningen åbner det du skriver med det samme:
  "esp" går direkte til ESP. Små bevægelser på listerne når musen er over dem.
- **Auto Follow ryster ikke kameraet.** Kameraet drejer nu blødt hver frame i
  stedet for i hop 20 gange i sekundet, og det skifter ikke længere mellem to
  måder at styre på hver gang botten hopper. Gælder også gå-til-celle.
- **Hurtigere pathfinding.** Botten sprinter gennem bløde sving og sprint-hopper
  på lige stræk. Den hopper nu også over huller der er 2 blokke brede, med
  sprint. 3 brede prøves ikke, et miss er et fald.
- **Mod-brugere.** Se hvem i nærheden der også har modden, med et lille
  mærke over navnet og en liste under Spillere. Slå "Vis mig for andre" til,
  så blinker et bukseben på dit skin kort. Det er skin-indstillingen der
  sendes, ikke billedet, så det virker også med et skin uden outer layer.
  Slået fra som standard.
- **Piletaster i søgningen.** Op og ned går gennem det der er fundet.
- **Auto Følg afstand.** Vælg hvor tæt den går på, 1 til 6 blokke.
- **Ruten på jorden.** Gå til celle og Auto Følg viser ruten som en linje i
  accentfarven, fra dine fødder, svag gennem vægge.
- **Nulstil placering.** En knap under Udseende sætter alle bokse tilbage.
- **Celle-deling er fjernet.** Modden sender ikke længere scannede celler
  nogen steder hen, og den bruger ingen hjemmeside. Fanen Deling og
  `/celler bot` er væk. Opdateringer kommer stadig fra GitHub.
- **Spiller Info kan udvides.** Klik på boblen med musen fri, og hele Spiller
  Info-skærmen åbner, nu i samme look som menuen.
- **Aim Assist gennem vægge**, når du slår det til. **Vis hvem den er på**
  tegner den, den har låst på, som figur, outline eller en outline der pulserer,
  alle gennem vægge. **Reach-cirkel** viser på
  jorden hvor langt den låser på, og bliver grøn når den er på nogen. Alle tre
  ligger under Aim Assist, fanen Sigte.
- **Spiller Info-boblen kan klikkes op.** Med en menu åben, også modets egen,
  ligger boblerne oven på menuen. Klik på Spiller Info-boblen, så viser den
  alle cellerne med gang. Klik igen for mindre.
- **Click assist i Aim Assist.** Klikker med når du selv klikker og sigtet er
  på dem, op til det antal klik i sekundet du vælger (6 til 16, dine egne
  tæller med). Et klik der kommer lige før du rammer, venter op til to ticks
  og går igennem når du er på dem. **W-tap efter et hit** slipper W kort efter
  et slag mens du løber, så det næste slag giver sprint-knockback igen. Under
  Aim Assist, fanen Klik. Begge er slået fra til at starte med.
- **Figur-ESP viser rustning med skins og det de holder.** Rustningen bag en
  væg har de samme skins som på spilleren selv, og sværd, bue eller blok i
  hånden bliver tegnet med.
- **Spiller Logger viser spilleren som de stod**, med skin, rustning og det de
  holdt, gennem vægge som figur-ESP, i stedet for en hvid kasse. Udstyret huskes
  mens de er i syne, så de står med det, selv om serveren tager det af dem når
  de logger ud. Kassen kommer kun når spilleren aldrig blev set. Teksten over
  dem viser ikke længere hvor mange meter væk de er.
- Auto Armor har ikke længere sin egen tast (R).

- **Profiler.** Gem det du har slået til og fra under et navn, for eksempel
  "PvP" og "Mine", og skift mellem dem med P. Under tandhjulet. Lister og
  bots som Auto Mine skifter aldrig med.
- **Dine celler siger til før de løber ud**, 24 og 3 timer før, så du når at
  betale. Listen under Mine viser også hvor lang tid der er tilbage.
- **Spiller Logger** siger til når en der loggede af kommer igen, og hvor længe
  de var væk. Boksene kan blive i op til 12 timer, viser afstanden, og der er en
  liste over dem i vinduet.
- **Beskeder i bobler, ikke i chatten.** Alt modet siger kommer i en boble nederst
  til højre. Den fylder kun det teksten kræver, og lang tekst bliver stående
  længere. Det samme to gange er én boble. Slår du Beskeder fra, kommer de i
  chatten. Lister du selv beder om med en kommando, som /celler help, er stadig
  i chatten.
- **Spiller Info fylder ikke chatten.** Svaret fra serveren bliver skjult og samlet
  i én boble med spilleren i 3D: hvor mange celler, hvilke og hvis. Før slap nogle af linjerne
  igennem, og tal i andres beskeder kunne blive regnet for celler. Det samme
  gælder Mine celler.
- **Kun boble** (Spiller Info): shift + højreklik giver kun boblen i hjørnet, og
  det store vindue bliver væk. Slået fra som standard.
- **Staff-listen passer sig selv** (Spillere, Staff). Modet læser rangen foran navnet i
  chatten: nye kommer på, og en der skriver med almindelig rang igen, ryger af. Du
  kan selv tilføje og fjerne, og det bliver der ikke lavet om på. Du kan også
  kopiere Vagter eller Staff fra hjemmesiden og trykke Indsæt. ESP, navneskilte og
  Auto Mine bruger alle den samme liste.
- **Aim Assist** hjælper sigtet hen på den du slår på. Styrke, afstand og
  synsfelt kan sættes, og den rører aldrig bande og venner. Slået fra som
  standard, på eget ansvar: serveren kan give ban for det.
- **Modets taster virker ikke mens du skriver**: i chatten, på skilte, i bøger, ved
  ambolten og i søgefelter. Før kunne Auto Mine gå i gang midt i et ord.
- **Kill effekter.** Ti effekter når du slår nogen ihjel, eller en tilfældig.
  Kun du kan se dem. "Prøv den" viser en foran dig.

### Freecam

- **Flyver blødt.** Kameraet flytter sig for hvert billede, ikke 20 gange i sekundet,
  og det glider i gang og i stå. Glid kan være Fra, Lidt eller Meget.
- **Kroppen står stille.** Gik du fremad, da du slog det til, gik kroppen videre af
  sig selv, og serveren trak dig tilbage bagefter. Nu stopper alle taster med det
  samme, også drop og hotbar.
- **Du kan stadig blive rykket og slået.** Serveren ved hele tiden hvor du er, og
  kameraet kommer tilbage til der hvor kroppen er nu. Bliver du teleporteret,
  slukker freecam selv.
- **Musehjulet ændrer farten**, mens du flyver. To taster på én gang er ikke
  længere hurtigere end én.
- **Flyv hvor du kigger** kan slås fra, så W holder højden.
- **Renere billede.** Hånden og sigtet er væk, og du kan se din egen krop, hvor du
  efterlod den.
- Inde i en blok forsvinder resten af verden ikke længere.
- Holdt du en museknap nede, da du slog det til, gravede spillet videre på det
  kameraet pegede på. Det er rettet.

### Auto Mine

- **Crashen er væk.** Når den loggede af, fordi der var staff tæt på, crashede spillet
  i samme øjeblik. Nu logger den af og skriver på skærmen hvorfor.
- **Den finder selve skiltet.** Et skilt på en væg er en tynd plade, og botten
  sigtede på midten af blokken. Fra to ud af tre steder at stå ramte den forbi.
  Nu finder den et sted hvor skiltet kan ses, går derhen og klikker først når
  sigtet er på det. Har du valgt væggen bag skiltet, finder den selv skiltet.
  Svarer det ikke, prøver den fra et andet sted, og giver den op, siger den
  hvorfor.
- **En tur til skraldespanden bliver gjort færdig.** Før kunne den vende om og
  om igen på stigen, når der blev plads til én ting mere på vejen.
- **Er skraldespanden fuld**, lukker den og siger det, i stedet for at klikke på
  den samme ting for evigt.
- **Jern i en kiste.** Vælg en kiste som Jern-sted, så lægger den selv jernet i
  og miner videre. Uden kiste kan du vælge om den skal logge af eller bare stoppe.
- **Den bruger ventetiden.** Når minen er tom, tømmer den tasken før næste runde.
- **Kortere vej tilbage.** Den går direkte til blokken, ikke først til minens hjørne.
- **Jern i timen** står i vinduet.
- **Den sidder ikke længere fast på stiger.** Kanten øverst på en stige blev
  regnet for et gulv, så botten hang og hoppede dér for evigt. Nu skubber den
  den vej den skal af, og en rute slutter ikke hængende på en stige.
- **Huller bliver set mens den graver.** Den sniger sig ved kanten når et gravet
  hul er ved at trække den ned, springer over huller på én blok, og finder en ny
  vej med det samme hvis den er kommet væk fra ruten. På en kopi af minen: 1080
  ture ind, ud og på tværs i alle dybder, og ingen af dem sad fast.
- **"Minen er genopfyldt" kommer ikke igen og igen.** Det startede botten forfra
  midt i arbejdet.
- **Den får alt sit jern med.** Jern der faldt ud til siden blev liggende.
  Botten gik kun efter jern når den alligevel skulle hen til en blok uden for
  rækkevidde, og mens den miner er der næsten aldrig en. I minen, som er tre
  blokke bred, kom det meste med alligevel, fordi botten går hen over det: i
  to kørsler blev 0 og 2 af 19 stykker liggende. I en bred mine blev 15 af 37
  liggende, og laget blev ikke gjort færdigt. Nu henter den et stykke når
  blokken den er i gang med er færdig, og kun det den ikke alligevel går forbi
  lige om lidt. Intet bliver liggende i minen mere (seks kørsler i den smalle,
  fem i den brede), og et lag i minen tager under et sekund længere.
- **Jern lige under botten blev aldrig samlet op.** "Lige ved siden af mig" blev
  målt uden højde, så jern en blok nede i den udgravede rende talte som taget
  og blev hverken hentet eller samlet op.
- **Den husker sit jern når den bliver slukket og tændt.** Før var jernet på
  jorden ingens, når botten kom i gang igen, og blev liggende.
- **Jern der ligger alene i minen kan også komme med.** Det en anden har ladet
  ligge og er gået fra. Står der en spiller inden for 8 blokke af det, bliver
  det liggende. Slået fra som standard, for botten er bygget til at lade andres
  jern være: "Saml jern" under Gravning har nu tre trin (fra, kun mit eget,
  mit eget og løst jern).
- **Jern nede i stigeskakten ved siden af minen bliver ladt i fred.** På en stige
  er "gå hen mod det" det samme som at kravle op. Det er det eneste jern der
  stadig går tabt: et stykke fra rækken ved stigen kan trille derned (1 af 19 i
  én af seks kørsler).
- **Den går i gang med det samme efter login.** Stod botten i minen i det øjeblik
  verden blev indlæst, talte blokkene i de chunks der ikke var kommet endnu som
  gravet væk. Hele planen var "færdig", og botten stod stille til næste reset,
  medmindre minen var mere end halvt fuld.
- **Nye omrids.** Hver streg har nu en mørk kant under sig, så den kan ses på
  alle blokke: guld på sandstone og cyan på lapis kunne ikke. Hver ting har sin
  egen farve (minen, blokken den er på vej til, blokken den graver i, jern,
  ruten og blokke den har opgivet), hvor blokken før var cyan eller grøn, som
  er svære at kende fra hinanden. Minen tegnes stille, med svage kanter,
  tydelige hjørner og en ramme om det lag der arbejdes i, i stedet for at være
  det mest larmende på skærmen. Jernmalm i laget og jernet på jorden er
  markeret, med en streg hen til det stykke botten er på vej efter, og de tre
  steder den går hen (hakke-skilt, skraldespand, jern-sted) har hjørnemærker.
  Mens et sted bliver valgt, er blokken man peger på markeret.
- **Fire farvesæt:** Klar, Flipnote, PS1 og Klassisk (de gamle farver). Og der
  kan vælges mellem at se alt, kun blokken og jernet, eller intet. Under
  fanen Omrids.

- **Den går ikke længere i huller.** Hver lige gåtur, hen til en blok, hen til
  sit jern eller det sidste skridt tættere på mens den miner, bliver nu fulgt
  hen over jorden først. Fører den ned i et hul nogen har gravet, bliver turen
  ikke taget: blokken mines derfra hvor botten står, eller pathfinderen finder
  vejen udenom. Før blev der kun kigget efter huller på tre blokke eller
  dybere, og kun når den var på vej et sted hen. På et lag med seks huller
  nåede den gamle 43 af 60 blokke på 89 sekunder og stod 5 af dem i et hul. Den
  nye rydder laget på 56 sekunder uden at være i et.
- **Falder den i alligevel, graver den sig op.** Den gamle gjorde bunden af
  hullet til sit nye lag og blev stående og hoppe. Nu graver den en trappe op
  og fortsætter laget: fra to blokke nede er den oppe på 4 sekunder, fra syv
  blokke nede på 19. Kan slås fra under Gravning ("Grav op af huller"), og så
  tager den hullets lag som før.
- **Den kommer over en grøft på tværs af minen** ved at gå ned i den og grave
  et trin op på den anden side. Før blev den i grøften.
- **Den tager stigen ned i minen i stedet for at hoppe.** Fjorten blokke ned
  kostede fem et halvt hjerte ved hver tur fra skraldespanden, med stigen lige
  ved siden af. Et fald der gør ondt bliver nu først valgt når intet andet
  fører frem. Turen tilbage tager 10 sekunder i stedet for 6 og koster ingen
  liv.
- **Stigen ned virker.** Det gjorde den ikke: botten gik ind over stigen i fuld
  fart, sejlede ud på den åbne side og faldt hele vejen. Ingen så det, fordi
  den altid hoppede. Nu lister den det sidste stykke og holder sig midt i
  stigen på vej ned.
- **Lagene skifter retning.** Alle lag begyndte i samme ende, så botten gik
  hele minens længde tilbage efter hvert lag. Nu begynder næste lag hvor det
  forrige sluttede. De første 20 blokke af et nyt lag tager 18 sekunder mod 22.
- **Oprydningen efter et lag virker igen.** En linje fra juli gjorde at laget
  altid "allerede var skiftet", så blokke der var sprunget over blev stående
  til minen blev nulstillet.
- **Den sender ikke længere grave-pakker mod luft.** "Spøgelsesblok"-tjekket gik
  i gang hver gang botten rørte et trin eller en væg, slog på luften over det
  to gange i sekundet og smed sin rute væk efter 1,2 sekund.
- **En blok bag en anden bliver ikke opgivet.** Blokken i vejen blev minet
  først, mens uret for den egentlige blok løb, så efter 2,8 sekunder blev den
  skrevet af uden at være rørt. Det samme skete med den første blok efter hver
  tur til skraldespanden.
- **Fanget i et hul med fuld taske** graver den en trappe op i stedet for en
  tunnel hen til stigen: 9 blokke og 18 sekunder til skraldespanden mod 22
  blokke og 28 sekunder.
- **Den graver ikke gulvet væk under sig selv** når der er hult nedenunder, og
  den går ikke efter jern der er trillet ned i et hul.
- **En blok i vejen der ikke vil gå i stykker** bliver opgivet efter 5
  sekunder, og ruten lægges udenom. Og den slår ikke længere på blokke uden for
  minen.
- **Ændrer minen sig under ruten, planlægges der med det samme.** Den bliver
  fyldt op, eller en anden graver gulvet væk: før opdagede botten det først
  efter tre sekunder som fastlåst.

### Celle Scanner

- **Præcise tider.** Skiltene skifter altid omkring 11, 31 og 51 minutter over hel, så
  tiden passer nu på et minut, også når du ikke selv har set skiltet skifte. Før
  kunne den være 20 minutter ved siden af. Har du set det skifte, er den på sekundet.
- **De skjulte minutter.** Over 24 timer står der kun hele timer på skiltet, og tiden
  kunne være 40 minutter for lav. Nu viser listen "~31h" og fra og til, indtil
  minutterne er kendt. Højreklik på skiltet, så kender den dem med det samme.
- **Husker listen** når du har lukket spillet.
- **Klokkeslæt** på listen: nedtælling, klokkeslæt eller begge.
- **Blok**: vis kun celler fra for eksempel BPRE.
- **Alarm for alle på listen**, samlet i én boble med klokkeslæt og afstand.
- **Ingen falske 0 sekunder.** Stod der det samme tal på skiltet som sidst, regnede
  den videre fra den gamle måling, også når den var måneder gammel og cellen var
  købt igen.
- **Celler der er løbet ud, mens du var væk, forsvinder fra listen.** Ingen ved om
  de er købt igen. En ledig celle ude af syne forsvinder efter to minutter.
- **Listen skriver "Ledig nu" og "Hvert øjeblik"**, ikke 0 sekunder. "ER LEDIG NU!"
  kommer først når skiltet siger det.
- **Glem alle celler** sletter nu alt: listen, kasserne, filen med steder og tider,
  og målingerne. Klik to gange. Dine egne lister bliver.
- **Celler du følger står altid på listen**, og alarmen virker også når du ikke
  står ved skiltet.
- Den husker 5000 celler, før 1000, og gemmer også de sidste når du lukker spillet.
- Et skilt bliver kun læst igen når teksten ændrer sig, og listen bliver skrevet ti
  gange i sekundet, ikke for hvert billede.
- Ejere med navne som "InfoKongen" gjorde at cellen ikke blev set.

### Pathfinderen (alle tre bots)

- **Botten går ikke længere ned i huller den selv planlagde udenom.** Ruten gik
  rigtigt uden om hullet, men styringen sigtede bagefter i lige linje mod et
  punkt længere fremme, og den linje blev kun tjekket for vægge, ikke for gulv.
  På en testbane med søjler og huller gik den gamle bot i et hul. Den nye går
  banen igennem på 8 sekunder.
- **Den skærer ikke hjørner mere.** Linjen tog heller ikke højde for at spilleren
  er 0,6 blok bred, så botten ramte hjørnet af væggen, hoppede på stedet og
  mistede farten. I en gang på én bloks bredde med otte sving stod den gamle 36
  ticks mast mod en væg. Den nye rører den ikke.
- **Den løber kun hvor der er plads til at stoppe.** Før sprint-hoppede den ind i
  hvert sving og slog mod den modsatte væg. Nu sprinter den når der er 3,5 blok
  fri bane, sprint-hopper ved 5, går det sidste stykke hen til svinget og
  bremser inden den drejer. I den smalle gang er turen blevet lidt langsommere
  (18 sekunder mod 15). På åben mark er den hurtigere (7,0 mod 8,2).
- **Den hopper ikke længere fordi den strejfer en væg.** Et hop kommer kun når
  ruten faktisk går en blok op.
- **Et fald der gør ondt koster.** Før talte kun faldets længde, så et langt
  fald slog altid en kort omvej. Et lige fald slår stadig en kæmpe omvej.
- **Gå til celle kan gå ned ad en stige**, og kan komme af en stige til siden.
  Før blev den hængende og kravlede op og gled ned igen.
- **Søgningen er meget billigere.** Hver blok blev slået op omkring 60 gange per
  knudepunkt. En søgning der ikke fandt vej kostede 1,24 millioner opslag og gav
  et hak i spillet, og botten prøvede igen hvert sekund. Nu huskes svaret mens
  søgningen kører, så den samme søgning koster 82.000 opslag, og en søgning der
  fejler venter 1, 2 og så 4 sekunder.
- **Gå til celle finder vej rundt om lange vægge.** Den billigere søgning giver
  råd til tre gange så stort et søgeområde. Før løb den tør, gik hen til væggen
  og blev stående.
- **Gå til celle mod en celle uden for synsvidde** går mod kanten af det indlæste
  område ad den bedste vej, i stedet for mod det nærmeste punkt i fugleflugt,
  som tit er en blindgyde.
- **Gå til celle kan ikke længere hænge to blokke fra målet.** Planlæggeren og
  ankomst-tjekket målte hver for sig, og var de uenige med en hårsbredde, blev
  ruten planlagt forfra hvert tick mens spilleren stod stille.
- **Hegn er ikke gulv.** 1.8.9 oplyser et hegn som 1,0 blok højt, men man støder
  mod det i 1,5, så planlæggeren troede botten kunne hoppe op på et.
- Loggen (`cellescanner-debug.txt`) får en linje per søgning med antal
  knudepunkter og millisekunder, og en linje når botten falder i et hul og når
  den er oppe igen.

- **Den falder ikke i huller på ujævnt terræn.** Efter et hop eller et sving kunne
  botten stå lidt ved siden af linjen og skære hjørnet over et hul. Nu går den
  udenom på fast grund når den kan. På 354 tilfældige ture over bakker med huller
  og søjler gik faldene fra 9 til 0, og gangene hvor den sad fast fra 55 til 1.
- **Den hopper op ad en kant før den rammer den**, og går skråt op og ned ad
  bakker. Turene er 11 % hurtigere.
- **Auto-Følg** leder fire gange så langt efter en vej, så den ikke ender i en
  blindgyde mellem huse.
- **Den lærer af at sidde fast.** Står botten tre sekunder på det samme skridt
  uden at komme videre, koster det skridt 30 blokkes omvej i de næste to
  minutter, mere hver gang. Så går den udenom, hvad end der stoppede den: en
  spiller i vejen, en blok den læste forkert, eller serveren der skubbede
  tilbage. På en bane med en dør den ikke kan komme igennem stod den gamle bot
  fast for altid. Den nye går rundt efter ét forsøg.
- **Stiger:** den sigter midt ind i skakten i stedet for mod væggen ved siden
  af, går ned ad den rigtige skakt når to stiger står side om side, hopper op på
  trinnet under en stige der hænger over det, og kravler ikke op ad en stige når
  ruten bare går hen over gulvet ved foden af den.
- **Halve blokke og trapper:** fra en halv blok op på en trappe eller en hel
  blok er 1,5 blok, og det kan man ikke hoppe. Den tager nu en anden vej. Den
  starter også rigtigt når den står på en halv blok, et trin eller et hegn.
- **Bryggestativ, gryde, lemme og kister bliver læst som spillet selv ser dem.**
  Et bryggestativ blev før læst som 0,125 eller 1,0 høj, alt efter hvad der sidst
  var tegnet, så botten gik ind i stangen. Glasruder og jerntremmer er ikke gulv.
  En lukket lem går den hen over som et tæppe.
- **Den holder W nede.** Den slipper ikke længere W for at stoppe et sprint,
  og den holder W inde gennem sving op til 90 grader. Op ad en halv blok, et
  snelag eller en trappe går den bare, uden at hoppe: man går selv 0,6 blok op.
  På de tilfældige baner trykker den W halvt så tit (1,1 mod 2,3 gange per 10
  blokke), hopper på trappebanerne en tredjedel så meget, og når 7 % hurtigere
  frem.
- **Testet med tilfældige baner.** Seks slags baner (bakker, rum, rod, mine,
  grøfter, trapper) bygges tilfældigt og gås med de samme taster som botten
  bruger i spillet. Før sad den fast på 23 af 360 ture. Nu kommer den frem på alle
  10.800 af 10.800, og en søgning tager under 0,1 ms.

### Auto Drop

- **Den smider aldrig hakker.** Skraldefilteret smed træ- og stenhakker ud, og det
  kunne ikke slås fra, for knappen var væk. Det skiftede også plads og smed i
  samme tick, så serveren nåede at smide det man stod med, tit hakken. Auto Mine
  smed desuden det der lå på plads 1 når tasken var fuld ved et køb.
- **Du vælger selv hvad der ryger ud.** Klik på tingene i din taske eller på listen
  under den. Ting med navn eller enchant bliver liggende, medmindre du vælger dem.
- Ligger under Automatik.

### ESP

- **Outline virker.** Før hang den på spillets egen tegning af spilleren, og den
  sker ikke når LabyMod springer spillere bag vægge over. Nu tegner modden selv
  figuren, som i FastPlace.
- **Fem nye valg**: skin gennem vægge, liv, streger, pile mod dem
  uden for skærmen, og rustning og våben.
- **Blok ESP**: vælg selv hvilke blokke du vil se gennem vægge, og om ting på jorden
  skal med.
- 2D-boksen hopper ikke længere når nogen går tæt forbi.
- **Glow**: et skær rundt om spilleren, og skinnet som det er, også gennem vægge.
  Farven følger spilleren, eller du vælger en af ni.
- **Figur**: kun skinnet gennem vægge, uden noget rundt om.
- **Rustningen kan ses på figuren gennem vægge.** Før blev det nøgne skin malet
  hen over den, også på spillere du kunne se i forvejen.
- **Omrids** er nu én streg uden om spilleren. Før blev alle kanter inde i
  figuren også tegnet. Rustningen er med.
- **Fyld**: farve inden i formen, eller kun stregen. Virker på alle fire former.
- **Monstre, dyr og ting på jorden** kan få bokse med navn og afstand.
- **Rød når de bliver ramt** kan slås til.

### Rettet

- Opdateringen hentede samme version igen ved hvert skift af verden. Den tjekker
  nu filen den har hentet, og lægger den gamle tilbage hvis skiftet går galt.
- Indstillingerne kan ikke længere gå tabt hvis spillet lukker mens de gemmes.
- Auto Eat spiser ikke råddent kød, edderkoppeøjne eller guldæbler.
- Auto Fish og Auto Crate holder pause mens et andet vindue er åbent.
- Anti AFK, Auto-Følg og Gå til celle slipper tasterne når man forlader verden.
- Loggen fylder højst 5 MB og skriver ikke til disken hvert tick.

### Til dem der bygger modet

- `./gradlew pathTest` kører planlæggeren uden for spillet mod 80 tjek, blandt
  andet 300 tilfældige baner hvor hver rute skal være lovlig og den billigste.
- `CELLE_GAMETEST=1 ./gradlew gameTest` laver en testverden i dev-klienten og
  slipper botterne løs på tretten baner, to af dem med jern i minen.
  `CELLE_GAMETEST_ONLY=mine` kører kun dem med det i navnet, og
  `CELLE_GAMETEST=trace` skriver spillerens position for hvert tick. En bane
  hvor nogen har haft en skærm åben imens, bliver mærket som forstyrret. Til
  sidst åbner den vinduet og trykker på knapperne.
- `./gradlew hubPreview` tegner alle sider i vinduet til billeder uden spillet, og
  klikker, skriver og søger i det.
- Ingen af testene kommer med i jar-filen.

## 4.18.1

- **Rapportering er slået til igen.** Relayen er oppe, så rapporter går til
  `klunkefar.com/api/report`, som ligger inde med Discord-webhooken og sender
  videre. Der følger ikke længere noget hemmeligt med i jar-filen.
- Slået til én gang for alle, på samme måde som den blev slået fra i 4.18.0.
  Derefter bliver dit eget valg respekteret igen.

## 4.18.0

- **Modet samler ikke længere et maskin-fingeraftryk.** Licens-tjekket lavede en
  MD5 af OS-navn, arkitektur, brugernavn og MAC-adressen på det første rigtige
  netkort, sendte den til licensserveren i URL'en ved hvert tjek, og gemte den i
  config'en som `verifiedHwid`. Licens-låsen er væk, og det er koden der lavede
  fingeraftrykket også.
- **Fingeraftrykket bliver også slettet fra config-filer der allerede har et.**
  Filen skrives om uden det næste gang modet starter, i stedet for at det ligger
  og venter på at en tilfældig indstilling bliver ændret.
- Intet i modet læser en MAC-adresse eller nogen hardware-oplysning længere.
  Teksten `verifiedHwid` findes stadig i jar-filen: det er navnet på det felt der
  bliver **slettet**, ikke noget der bliver indsamlet.
- **Discord-webhooken er ikke længere bygget ind i modet.** Alt der sendes til en
  klient kan læses af den der har klienten, så den var reelt offentlig: den lå i
  det offentlige repo, i historikken, og inde i hver eneste udgivne jar.
  Rapporter går fremover til en relay vi selv kører.
- **Rapportering er slået fra indtil den relay er oppe.** Ellers ville hver klient
  sende til en adresse der ikke svarer. Den bliver slået til igen i den version
  der følger efter relayen.
- Fjernet 651 linjer kode ingenting brugte: licens-låsen, en ubrugt toggle-knap
  og et notifikationssystem der aldrig blev koblet til noget.

## 4.17.0

- **Player Logger har fået sin egen skærm** med en **Ryd markeringer**-knap, så
  alle logout-kasser kan fjernes på én gang i stedet for at man skal vente de
  femten minutter ud. Knappen viser hvor mange der er, og viser bagefter at de
  er væk.
- Ryd fjerner også de tjek der er undervejs, så en kasse ikke dukker op et
  sekund efter man har ryddet og får det til at se ud som om knappen ikke
  virkede.
- Player Logger åbner nu den skærm når man klikker på den i listen, i stedet
  for bare at slå til og fra. Selve til/fra-knappen sidder øverst på skærmen.

## 4.16.5

- Debug-loggen er fjernet igen. Den fandt det den skulle: at kassen faktisk
  blev lavet, at tab-listen er til at stole på, og at grænsen på 32 blokke
  skjulte logouts. Player Logger opfører sig præcis som i 4.16.4, den skriver
  bare ikke længere en fil.

## 4.16.4

- **Logouts længere væk end 32 blokke blev tavst overset.** Debug-loggen fra en
  rigtig session viste at tab-listen klarer hele arbejdet selv: alle der gik ud
  af rækkevidde kom tilbage som stadig online og blev afvist, og de rigtige
  logouts kom tilbage som væk. Imens blev alt mellem 33 og 46 blokke aldrig
  engang kigget på. Grænsen er nu 64 blokke, så den dækker hele rækkevidden i
  stedet for at gemme sig under den.
- **Ingen falske kasser når man skifter verden.** Alle entities forsvinder på én
  gang og positionerne er ikke synkroniseret endnu. I loggen gav det en
  markering på 0.5, 68, 0.5 med afstand nul, efterfulgt af en flok spillere der
  "forsvandt" ni hundrede blokke væk. Der ventes nu fem sekunder efter ankomst.

## 4.16.3

- **Logout-markeringen er nu en hvid 3D-kasse** med svage flader og en klar
  kant, i stedet for en rød trådramme.
- **Ingen chatbesked mere når nogen logger ud.** Kassen i verden siger det, og
  siger hvor, hvilket var det der betød noget.
- Manglede en bounding box, blev der før ikke tegnet noget som helst. Nu bygges
  der en på spillerstørrelse omkring positionen i stedet.
- Skriver nu `cellescanner_logger_debug.jsonl` i config-mappen med hvad
  klienten faktisk så ved hver beslutning: afstand, om spilleren talte som
  rigtig, og om tab-listen stadig havde ham. Det er til at finde ud af hvor det
  går galt, hvis kassen stadig udebliver.

## 4.16.2

- **Player Logger opdagede aldrig at nogen loggede ud.** Den eneste ting der
  kunne lave en markering var en besked i chatten fra serveren om at nogen
  forlod spillet, og den besked er slået fra på serveren. Så uanset hvad der
  skete, blev der aldrig sat en kasse.
- Den bruger nu det klienten selv kan se. **Afstand:** serveren holder op med
  at sende en spillers entity omkring 48 blokke ude, så en der går sin vej
  forsvinder ude ved kanten, aldrig ti blokke foran næsen af dig. Forsvinder
  nogen inden for 32 blokke, er det ikke gåen. **Tab-listen:** en der stadig
  står på listen er stadig online, så det er et sikkert nej.
- Der ventes 1,2 sekund før der dømmes, fordi entityen og tab-listen kommer i
  hver sin pakke og ikke rammer samtidig.
- NPC'er laver ikke længere falske markeringer, og en spiller der ikke nåede at
  stå på tab-listen da han dukkede op, bliver ikke længere behandlet som en NPC
  resten af tiden han er i syne.
- Chat-beskeder virker stadig hvis serveren slår dem til igen, og de virker nu
  uanset om beskeden kommer før eller efter entityen forsvinder. Før tabte den
  altid det kapløb. Rang-præfikser som `[VIP] Navn forlod spillet` genkendes nu.
- **Celle Buyer tæller nu de celler den køber**, og tallet vises i menuen.
  Tælleren kunne aldrig komme i gang før: intet kaldte den, og der var ingen
  reference til at kalde den med.

## 4.16.1

- **Celle Buyer klikker nu indtil skiltet skifter, ikke indtil den selv tror
  tiden er gået.** Forudsigelsen siger kun hvornår den skal *begynde*. Kun
  skiltet kan sige at cellen er ledig, så den bliver ved indtil status faktisk
  skifter: enten til TIL SALG (og så køber den), eller tilbage op i tid fordi
  ejeren har forlænget eller en anden nåede først.
- Konkret fejl: når nedtællingen ramte nul mens skiltet stadig sagde SOLGT,
  blev målet droppet i stedet for at blive spammet. Det er præcis det øjeblik
  der betyder noget.
- Sikkerhedsgrænse: den giver op efter `celleBuyerMaxOverrunSeconds` (som
  standard 120) hvis skiltet aldrig skifter, så den ikke klikker på det samme
  felt resten af sessionen.
- **Baggrundspartiklerne i menuen kunne ikke ses.** De blev faktisk tegnet hele
  tiden, men gennemsigtigheden endte omkring 35 ud af 255 for en typisk partikel
  og en tredjedel af det for glorien, altså et par RGB-værdier fra baggrunden.
  Partiklerne er nu lysere, glimtet falder ikke længere ned i det usynlige, og
  kernen fylder lige så meget som partiklens egen størrelse.

## 4.16.0

- **Timeren var forkert, og den blev mere forkert jo længere ude cellen var.**
  Et celle-skilt tæller ned i skridt på tyve minutter, og både nedtællingen og
  Celle Buyer regnede fremad ved at gange en konstant med antallet af skridt.
  Konstanten var 1199600 ms. Toogtyve målinger fra din egen log siger cirka
  1200468 ms, altså 868 ms for lidt pr. skridt: 2,6 sekunder for tidligt en
  time ude, 10,4 sekunder fire timer ude, 52 sekunder tyve timer ude.
- Skridtets længde bliver nu **målt i stedet for antaget**. Hver gang klienten
  selv ser et skilt skifte, er tiden siden sidste skift en måling. Estimatet er
  medianen af de seneste 32 og bliver gemt, så en ny session starter der hvor
  den forrige slap. Nedtællingen og Celle Buyer læser det samme tal og kan
  derfor ikke være uenige om hvornår nul er.
- **Celle Buyer klikker tidligere jo mere usikker forudsigelsen er.** En celle
  tyve minutter ude er præcis; en tyve timer ude er et gæt ganget med tres. At
  klikke på et skilt der stadig er solgt koster ingenting, så forspringet er
  det billige at bruge.
- **Scanneren skanner hvert tick når et skridt er på vej**, i stedet for én
  gang i sekundet hele tiden. Anker-øjeblikket var før op til et sekund for
  sent, og alt andet arvede det. Det er et kort ryk hvert tyvende minut, ikke
  en permanent hurtigere løkke.
- Skanningen er nu pakket ind, så ét dårligt skilt ikke tager hele addonen med
  sig indtil man logger ind igen.
- Scanneren byggede fire strenge og to versaler-kopier for hvert skilt i
  verden, hvert sekund. Det er nu cirka en tredjedel.

## 4.15.0

- **Fjernbetjent tvungen opdatering.** Fra brugere-siden kan en opdatering
  gøres påkrævet. Den skriver et lille flag ind i feeden som klunkefar.com
  serverer, og klienter spørger efter det hvert femte minut. Nævner flaget en
  nyere version end den der kører, bliver den hentet med det samme, uden at
  spørge og uanset om auto-opdatering er slået fra.
- Flaget indeholder et versionsnummer og intet andet. Det indeholder aldrig en
  download-adresse, så det værste et forfalsket flag kan gøre er at sende
  klienter hen til den GitHub-release de i forvejen henter fra. Det kan ikke
  sende dem et nyt sted hen.

## 4.14.0

- **Freecam.** Kameraet kobles af spilleren og flyver frit, mens du selv står
  stille. Alt sker hos dig: spilleren bliver hvor den er, sender ingen
  bevægelse, og museklik bliver slugt så længe kameraet er ude. Sigtelinjen
  udgår fra kameraet, så et enkelt klik ville ellers sende et pakke om en blok
  hundredvis af blokke væk og gennem vægge.
- ESP, navneskilte, stier og de andre overlays regnede deres position ud fra
  spilleren, men verden bliver tegnet omkring kameraet. De to er de samme lige
  indtil Freecam skiller dem ad, og så lå kasserne og drev i luften præcis så
  langt som kameraet var fløjet. Rettet ni steder, alle gennem den samme
  hjælper nu.
- **Navne ESP** tegner kun navne. Kasserne var ESP-addonens opgave i forvejen,
  og med begge tændt fik hver spiller to.
- Titel og Lyd under Tema virker nu. De blev gemt og indlæst og aldrig læst af
  noget som helst, så alle tre titelstile så ens ud og alle alarmer spillede
  det samme. Lyd-knappen afspiller valget så man kan høre det.
- VK Stealer hedder Last hit. Jernlåge Lyde hedder Iron door lyde.
- Auto Armour, Mine Tracker og Skralde-Filter er lagt på hylden. Auto Armour
  fordi serveren afviser begge veje til at tage rustning på: både klik i
  inventaret og højreklik. Det er ikke modet, det sker også når man selv
  shift-klikker.

## 4.13.1

- Licenstjekket spørger nu license.klunkefar.com. Begge navne rammer den samme
  tjeneste gennem den samme tunnel, så ældre versioner virker stadig.

## 4.13.0

- Siden er flyttet til klunkefar.com, og bot-tjekket spørger nu den adresse.
  ottomansfield.com svarer stadig med den samme fil, så ældre versioner
  bliver ved med at virke - de spørger bare det gamle sted.

## 4.12.1

- To overlays tændte for blending og slukkede aldrig igen. GL-tilstand er
  global, så alt hvad spillet tegner bagefter arver den. Det er sådan en HUD
  bliver ved med at ændre hvordan helt andre ting ser ud, og kun mens den
  tilfældigvis er på skærmen. Begge rydder op efter sig nu.
- Telefonens ur byggede en ny datoformatter for hvert billede for at tegne et
  klokkeslæt der skifter én gang i minuttet. Nu bliver den lavet én gang.

## 4.12.0

- Rapporter sender nu hvor cellen faktisk står, og hvilken gang den er på.
  Modet har hele tiden vidst det: CellePositions husker hvert skilt klienten
  har scannet, og gangen kommer fra serverens eget svar. Det er bare aldrig
  blevet sendt, så alle andre havde en liste over celler uden at vide hvor
  nogen af dem er henne.
- En position bliver kun overskrevet af en rapport der selv har en, så en
  ældre klient ikke kan slette hvad en anden har bidraget med.

## 4.11.1

- Rapporter sender nu kontoens id med. Et Minecraft-navn er ikke en identitet:
  en konto kan skifte navn, og det gamle navn er derefter frit for en anden at
  tage. Kun på navnet ser et navneskift ud som en ny person og deler én
  spillers historik i to. Klienten har allerede id'et fra sin egen spilprofil,
  så det koster ingen forespørgsel.
- Forbindelser bliver lukket efter brug. Tre steder kaldte aldrig disconnect,
  så hver forespørgsel efterlod sin socket. Bot-tjekket er det der betyder
  noget, for det kører hvert par minutter så længe spillet er åbent.

## 4.11.0

- Deling siger til hvis botten ikke er der. En webhook der svarer 204 beviser
  kun at Discord tog imod beskeden, ikke at noget har læst den. Modet kigger
  derfor på botens eget output og hvornår det sidst blev skrevet: friskt
  betyder online, gammelt betyder at den er gået i stå, og intet svar betyder
  at endpointet ikke er tilgængeligt. Status står på Celle Bot-skærmen, og
  chatten siger kun til når tilstanden skifter, ikke ved hver rapport.
- Rapporter sendes uanset hvad status siger. Botten læser nu det der ligger og
  venter i kanalen når den starter op, så en rapport sendt under nedetid bliver
  forsinket i stedet for tabt.

## 4.10.0

- Bande ESP is just ESP. It has not been bande-only for a long time: it
  colours bande and friends, vagter and everyone else, and the all-players
  switch made the old name actively misleading. An existing config carries
  across, and the bande concept itself stays, since that is still who the
  colours are about.
- The menu shows what is switched on. A panel beside it lists every active
  addon wherever it lives in the categories, left-click for its settings,
  right-click to switch it off. It scrolls, fades in and out with the last
  addon, and only appears when there is room beside the card.
- Reference screens are not listed as active. A price guide being "on" is not
  something you are running.
- Auto Armour actually puts the armour on. It shift-clicked the piece, and
  vanilla only routes that into the armour slot when the slot is empty; any
  other time it moves the item between the inventory and the hotbar, which is
  why the inventory opened, armour moved, and none of it ended up worn.
- A hovered menu button lost its left and right edges. The list is clipped to
  exactly the button width and hovering grows a button by 2%, so the sides fell
  outside the clip and left two lines hanging in the air.
- The menu replayed its entrance animation continuously. It decided the active
  panel was out of date by comparing how many addons are on against how many
  rows fit, which with more than nine active is never equal, so it rebuilt
  itself every tick at every screen size.
- Tving genhentning on the Opdatering screen, and `/celler update force`.
  Reinstalls the newest release whatever the version numbers say, for a jar
  that is the right version but wrong: a build replaced under the same number,
  or a download that landed damaged.
- A fresh install starts with every addon switched off, so nothing begins doing
  things to your game before you have asked. Celle Bot and Opdatering stay on,
  since a client that never reports is invisible to everyone else and
  auto-update is how a new install stops being an old one.
- Joining a server tells the bot you are here, so you appear on the website's
  user list straight away instead of only after walking past a celle sign.

## 4.9.0

- A green vagt box no longer lands on anyone whose username happens to contain
  "vagt". The check tested the username for "vagt", "guard", "officer", "mod"
  and "admin" as plain substrings, so Vagtel, Nomad and Modest were all staff as
  far as it was concerned, and "mod" alone catches a lot of names.
- The roster of 109 real accounts is the authority, and your own staff list is
  matched on the whole username. It used to also accept a list entry appearing
  anywhere inside a display name, which turned one short entry into a match on
  half the server.
- Guessing from rank words is off by default. With it on it only ever looks at a
  bracketed rank the server assigned, like "[Vagt] Otto", never at the username.
- Spiller Logger waits for the server to say somebody left. It reported anyone
  walking out of render distance as a logout. The tab list was supposed to tell
  those apart, but this server drops distant players out of tab too, so it
  confirmed the false ones rather than filtering them.
- Their last position is kept when their entity goes away, so when the leave
  message does arrive the marker still lands where they were standing. A rejoin
  message clears the marker.

## 4.8.2

- Navne ESP now colours the name you actually see. The server does not use
  player nametags at all: it hangs an invisible armour stand above each player
  and puts the name on that. The addon only ever touched the player's own tag,
  which nothing renders, so recolouring it changed nothing and names stayed
  grey. Armour stands are handled now, and only when a player is standing under
  one, so holograms and celle signs are left alone.
- The label is kept exactly as the server writes it, rank and all, minus the
  colour codes. Only the colour changes.
- Bande ESP's outline renders through walls again. Switching the depth test off
  was not enough on its own, because the model renderer sets up its own state
  between that and the actual draw and turns it straight back on. Forcing the
  depth comparison to always pass survives that, since it neuters the test
  itself rather than setting a flag somebody else is free to flip back.
- The build no longer drops a copy of the jar on the Desktop.

## 4.8.1

- Navne ESP drew names in whatever dark colour the server prefixes them with,
  which made them hard to read. The tag used the server's formatted display
  name, and the colour codes inside that override the colour passed to the font
  renderer, so the addon's own colour never applied. It draws the plain username
  in its own colour now, and only keeps the server's formatting when colouring
  by role is switched off.
- Stronger dark backing behind the name for contrast.
- A colour too dark to read as text is lifted until it is readable. The palette
  is shared with the ESP boxes, where a dark colour is still a perfectly good
  outline, but the same colour as text is a smudge. The three shipped colours
  are untouched; only a genuinely dark custom one is raised, keeping its hue.

## 4.8.0

- Navne ESP is a real addon now, under Tracking. It was written but never
  registered on the event bus and its tile was commented out, so it had no way
  of running at all. That is why nothing ever appeared.
- Names are tinted by who the player is, sharing the Bande ESP palette so the
  two addons never disagree about someone's colour: bande and friends one
  colour, vagter another, everyone else a third.
- A name grows with distance and never shrinks below normal, so a far-off one
  stays readable instead of collapsing into a smudge. How fast it grows is a
  setting, and it is capped, because without a ceiling a name across the map
  covers the screen.
- Settings for through-walls, colouring, a distance limit and showing only
  bande and vagter, which is what keeps a busy area from becoming a wall of
  overlapping text.
- Past the distance limit the vanilla nametag is left alone rather than
  cancelled, so a distant player still has a name instead of none at all.
- It defaults to off. It used to default on while being dead code, so simply
  wiring it up would have switched tags on for everyone who never asked.
- Fixed Bande ESP's outline mode corrupting the view. The handler that sets up
  the outline returns early for a player who is not highlighted, without
  pushing anything, but the handler that cleans up popped the matrix stack
  regardless. Popping a matrix nobody pushed underflows the stack and every
  draw after it uses the wrong matrix, which with one unhighlighted player in
  sight was every frame.

## 4.7.1

- "Skift hakke ved" was a flat number of durability points, and that is what
  made the bot look like it could only use one kind of pickaxe. A gold pickaxe
  only holds 33 durability in total, so any threshold above 33 meant a brand new
  gold one was never good enough to pick up. Above 132 the same went for stone,
  above 251 for iron. The stepper went to 500.
- It is a percentage of each pickaxe's own durability now, so 20% means the same
  thing for a gold pickaxe as for a diamond one and no kind can be ruled out by
  accident. Zero still means use it until it breaks.
- The control sits on the Hakker screen next to the pickaxe switches, which is
  where it was actually being looked for. The row in Finjustering edits the same
  setting rather than being a second, competing one.
- An existing points value is converted rather than dropped, read against an
  iron pickaxe and capped at 50%, so no setting carried over can leave a fresh
  pickaxe of any kind unusable.

## 4.7.0

- Auto Mine, Indstillinger, Hakker: pick which pickaxes the bot may mine with.
  The five vanilla kinds each have a switch, and the button shows what is on
  without opening it. Defaults match what the code did before, so nothing
  changes until you say otherwise.
- A pickaxe the server made itself is now always allowed. The old whitelist
  named the five vanilla items and rejected everything else, so a custom
  pickaxe was refused and the bot stood next to a working tool it would not
  pick up. That is the likelier reason it looked iron-only, since gold and
  diamond were already permitted.
- Turning every kind off is called out on both screens rather than leaving the
  bot standing in the mine with nothing it is willing to hold.

## 4.6.0

- Auto Mine has named mines now. Each one keeps its own area and its own three
  positions, so a second mine is a second profile rather than re-teaching the
  bot every time you move. Under Auto Mine, Indstillinger, the top button names
  the mine you are editing and opens the list.
- The pickaxe sign and the Skraldespand can be set by pointing at them. Both
  were compiled in, aimed at one mine on one server, so the bot only ever knew
  how to buy a pickaxe and empty its bag in that one place.
- Where mined iron is handed in was hardcoded the same way and is now part of a
  profile too. Leaving that one fixed would have meant a second mine worked
  right up until the bag filled with iron.
- A mine with nothing set still uses the built-in positions, so an existing
  setup keeps working untouched, and a config from before this becomes your
  first profile with its area intact rather than being reset to the default box.
- Ryd mine-område cleared a field the bot had stopped reading, so it looked like
  it worked and changed nothing. It clears the selected mine's area now.

## 4.5.4

- Celle Buyer aimed at the sign for the whole Klargør window instead of just
  before the click. Klargør can be set as far out as ten minutes and only means
  "watch this one", so with skjult sigte off it dragged the player's view onto a
  sign and held it there for minutes, and with it on it sent a steady stream of
  look packets at a single sign the entire time. It aims about a second before
  the click now, which is still ahead of it rather than sharing its tick.

## 4.5.3

- Clicking Celle Buyer in the menu opened nothing. It silently toggled the
  addon on and off instead, so the settings and the pick list could not be
  reached at all.
- The same bug hid ten other screens: Celle Bot, VK Stealer, Chest Alarm, Troll
  Lyde, Item Log, Anti AFK, Armour HUD, Prisguide, Opdatering and Auto Følg. All
  of them open properly now.
- The cause was a list of addon names kept in the hub, which decided whether a
  tile opened a screen or just toggled. Every addon added after the list was
  written was missing from it, and two names on it had no screen behind them at
  all. Each addon says for itself now, right next to the code that opens it, and
  the compiler will not accept a new addon that has not answered the question.

## 4.5.2

- `/celler buyer` opens the Celle Buyer, and `add`, `fjern`, `liste` and `ryd`
  manage the pick list from chat, so a celle can be picked while standing in
  front of it instead of typing the id back in from memory.
- Turning the buyer on with an empty pick list now says so in chat. That
  combination runs but never fires, and there was nothing to tell you why.
- The mod list showed a literal ${version} instead of a version number, on every
  build since the token was added. processResources already copies the
  resources, so the mcmod.info handling was adding a second copy on top of that
  and the expanded one was the copy being thrown away.
- The command help still described `/celler bot <url>`, which stopped existing
  in 4.2.4 when the webhook was built into the mod.

## 4.5.1

- Fixed "The batch file cannot be found" at the end of a Windows update. The
  helper that swaps the jar after the game closes ended by deleting itself, and
  cmd.exe reads a batch file as it runs it, so it was left looking for the next
  line of a file that was no longer there. The update itself had already
  applied by that point, since the jar is moved into place before that line, so
  this was a real error message about nothing. It exits the script before
  removing itself now.
- The helper waited forever for the old jar's lock to clear. A jar that could
  never be deleted, for instance because of file permissions, left a hidden
  process spinning until the machine was restarted. It gives up after a minute.
- The helper is written to the temp directory instead of the mods folder, where
  it never belonged.

## 4.5.0

- Celle Buyer only buys celler you picked. Valgte celler opens a list you type
  ids into, and nothing off that list is touched. This is on by default and an
  empty list buys nothing, because an addon that claims whatever happens to free
  up next to you is not something to leave running. Turn the list off if you
  really do want it to take anything in reach.
- Each picked celle gets a rainbow box in the world, colour running around the
  edges so it cannot be mistaken for the green and amber status boxes. Picks
  ignore the ESP distance limit and draw even with the general celle ESP switched
  off, since a short list you typed in by hand is worth seeing either way.
- Boxes come from the recorded position rather than the live scan, so a pick
  stays boxed once its sign has been seen even after you walk away from it. A
  celle that has never been scanned says so in the list instead of quietly having
  no box.
- Ids are matched without case. The same celle shows up as c1289 while owned and
  C1289 once free, and matching the sign's own casing would have split one celle
  into two and missed the buy.

## 4.4.0

- New addon, Celle Buyer. Claims a celle the moment it becomes buyable. The
  timing is not guesswork: every countdown value is an exact multiple of 1200
  seconds and the sign steps down one notch every 1199.6s, measured over twelve
  consecutive ticks, so a celle that expires on schedule can be predicted from an
  anchor taken twenty minutes earlier. It arms before the sign visibly changes.
- Skjult sigte sends the rotation in the packet only, so the camera never swings
  and you keep whatever view you were holding.
- Udvidet rækkevidde lets you stand back out of the crowd instead of pressed
  against the sign. Off by default and held at vanilla reach until you turn it
  on, then adjustable up to the six blocks the server will still accept. Past
  that is only rejected packets.
- Uses the sign by position rather than through whatever the crosshair is over,
  which is the part that survives a crowd. A player standing between you and the
  sign blocks the client raytrace but not this, and being knocked around only
  matters if it puts you out of reach.
- Forudklik starts clicking slightly before the predicted flip so the click is
  already in flight when the server releases the celle. Clicking a sold sign
  costs nothing, which is what makes the lead safe to spend.
- Also fires reactively, because a celle can be dumped from days out when an
  owner sells up and nothing predicts that. An armed target that gains time
  instead of losing it is dropped rather than clicked at, since an owner renewing
  one tick before expiry is the normal way a camp ends.

## 4.3.0

- The offset measurement was measuring nothing. The tick that takes a celle to
  zero lands about a millisecond before it becomes free, and that tick replaced
  the anchor first, so the prediction was always "free right now" and the answer
  was always 1ms. It predicts forward from the last anchor that still had time
  on it instead, which is the number an actual prediction would accumulate.
- Records whether the celle reached zero by counting down or was dumped there
  from days out. Both end up free, but only the first is predictable, and mixing
  them makes the measurement look far worse than it is.

## 4.2.9

- The timing summary hid the most interesting thing in the log. A countdown that
  goes UP is an owner buying more time, not a tick, and those were being counted
  as neither. They are reported separately now, because a celle you are waiting
  on can simply be renewed out from under you.
- Cadence is measured between two real ticks on the same celle. The stored gap
  could span a first sighting or a rehydration, which is not a cadence.
- Reports whether the values are exact multiples of the drop, which is what says
  the sign counts in fixed steps rather than continuously.

## 4.2.8

- Fixed the timing log throwing away the first anchor for every celle. It read
  the confirmed flag from before the update, which is false on the very first
  witnessed change, so an anchor was only kept from the second one onward. With
  signs refreshing every 20 minutes that cost a full cycle per celle before any
  measurement could begin. Use this build for measuring, not 4.2.7.

## 4.2.7

- Added a passive timing log for celle signs. It records only, never acts, and
  exists to answer two things that cannot be guessed: how often the countdown
  really changes and by how much, and how far a prediction of "this hits zero
  now" lands from the moment the celle actually becomes free. The sign shows
  whole minutes, so reading "5m" means anywhere from 300 to 359 seconds, and
  that hidden offset has to be measured before anything can be timed off it.
- `/celler timing` reports what the log has learned so far: the real tick
  cadence, the measured offset, and whether there is enough data to trust it.
- Writes to cellescanner_timing.jsonl next to the config. Off with
  timingLogEnabled in the config.

## 4.2.6

- A report that was rate limited past its retries, or failed on the network, was
  dropped silently. The scanner had already recorded that data as sent, so it
  would not try again until something else changed, which turned a rate limit
  into missing data rather than a delay. Failed reports are now offered again on
  the next scan.

## 4.2.5

- Celle Bot is now a tile in the menu, under Celler. It had no entry at all in
  4.2.4, so the only way to reach the on/off switch was the `/celler bot`
  command, which is not obvious.

## 4.2.4

- The reporting webhook now ships with the mod, so scanning is shared out of the
  box. There is nothing to paste in and nothing to set up.
- The webhook is fixed and cannot be pointed anywhere else. The Celle Bot screen
  is just an on/off switch and a test button now, and `/celler bot` takes
  `on`, `off` or `test`. Everyone reports into the same channel, so a client
  pointing somewhere else would quietly drop out of the shared picture.
- Reporting defaults to on. A config written before this, which had it off with
  no webhook, is switched on once, since that meant "never set up" rather than
  "turned off on purpose". After that your choice is kept.
- Celle scanner runs lighter. The upcoming list was rebuilt and re-sorted from
  scratch twice every frame, once for the HUD and once for the ESP. The ESP also
  measured the distance to every celle twice per frame, each with a square root.
  The sign scan cleaned all four lines of every sign in every loaded chunk before
  deciding it was not a celle sign at all.

## 4.2.3

- New addon, VK Stealer. Locks a vagt or officer in reach and lands the
  finishing hit. Because a crowd is usually beating on the same guard it holds
  off by default until the target is low, then commits. All 109 staff accounts
  are matched by exact username, with rank.
- Settings screen for VK Stealer: steal mode and its threshold, swing delay,
  reach, silent or smooth aim, line of sight, and what to do when health cannot
  be read. A live line shows the locked guard, their rank and health.
- Armour skins now apply when the server writes Protection as lore text rather
  than as a real enchantment, which is how guard and shop gear arrives. The
  golden helmet was the clearest case since it needs any enchantment at all.
- Theme screen fixes. The opacity slider and stepper disagreed on their range
  and the first fifth of the bar did nothing. Dragging a slider rewrote the
  config file on every frame. A custom accent colour left text green instead of
  following the theme. The live preview card could be dragged off screen with
  no way to get it back, and clicking it also pressed the button underneath.
- Drifting background particles behind the menus, in the theme colour, fading
  out around the card so they never cover the content.
- The open animation now runs on every screen instead of only the ones that had
  it copied in by hand.
- Button presses actually animate now. The press compression was being
  overwritten by the hover state on the very next frame.
- Click particles no longer fly faster on a high refresh rate machine.

## 4.2.0

- Fixed the broken Armour Skins textures. The MesterHolm set was flat and
  untextured, and iron armour was locked to it even when Hypixel+ was picked.
- New armour mapping: iron P2 Mineral, iron P3 Unstable Dragon, iron P4 Tank
  Wither, diamond P1 Vanguard, diamond P2 Rampart, diamond P3 Speed Wither,
  diamond P4 Shadow Assassin, and the enchanted gold helmet uses Divan.
- Added the real Mineral Helmet and Unstable Dragon Helmet head textures.
  Those two sets use player heads on SkyBlock, so they had no armour layer.
- The MesterHolm and Hypixel+ options render differently again, so the choice
  in the preview menu actually changes something.
- Inventory icons follow the selected texture pack and update without a
  restart. Iron P2 icons were missing entirely and have been added.

## 2.0.0

- Major AutoMine rewrite: state machine (DESTINATION vs MINING phases), pre-aiming target blocks, and immediate reach mining.
- Fast Mine addon: double-speed block breaking synchronized with manual player left-clicking.
- Smart Ghost Block Detection: automatic resync hits for client-air/server-solid desync and mining stalls.
- Dynamic Obstacle Pathfinder: routes around standing players and skips occupied target blocks.
- Proximity Layer Sweeps: clears closest unmined stragglers before descending.
- Visual Target Overlay: renders a wireframe box around current target block (cyan during travel, green during mining).
- Mine Area Outline: automatically hides when AutoMine is disabled.

## 1.1.6

- Scanned celler stay on the HUD and ESP through chunk unloads, relogs and
  deaths. A session cache holds every celle seen this run and clears at game
  close, so the "KOMMER SNART" list no longer empties when you walk away.
- Bande ESP boxes hug the player instead of standing off the model.
- The Bande member list scrolls, so every member is reachable (was capped at 4).
- Celle Finder is its own tile in the Celler theme, out of the scanner menu.
- Removed the Mine Celler radar.
- Anti-AFK can step to the side and back to the same spot ("Skridt til siden").
- Shelved the Mod-brugere addon for now.

## 1.1.5

- **Flip Case opening**: a CS:GO-style case-opening animation for FreakyVille's
  "Flip!" GUI. Shows the two players' 3D models on a reel that spins and eases to a
  stop on the winner (read from chat), with a ticking sound and win/lose sounds.
- **Auto-Fish**: an AFK fishing bot that reels in on the splash and recasts. It
  auto-equips a fishing rod from your hotbar and stops with a chat alert if you run
  out of rods.
- **Auto-Crate**: an automated crate opener that right-clicks crates while holding a
  key token (music disc), auto-equips keys from the hotbar, pauses during the chest
  animation, and turns off when you're out of keys.
- **Item Log overhaul**: the item-log HUD now tracks both pickups and losses, colour
  coded by rarity. Legendary (gold): heads, keys, Nether Stars. Rare (blue):
  diamonds/emerald blocks, weapons, armor. Uncommon (green): iron/gold gear + ingots,
  redstone, lapis, coal, tools. Common (grey): cobble, sandstone, wood, dirt. Losing
  items (drop/deposit) shows a red notification with a minus prefix.
- **Interactive Armor Skin previewer**: material (Diamond/Iron) and level (P1-P4)
  cycle controls in the skins selector, updating the 3D preview equipment live.
- **PortalRouting** for Walk to celle: routes through a portal entrance when the
  target celle's gang area is gated.
- Bug fixes: LabyForge duplicate-class startup crash, Auto Mine ladder look-away /
  slide-down, and Celle tracker "TIL SALG!" sign parsing.

## 1.1.4

- **Walk to celle**: a "Gå til celle" button in Celle Finder pathfinds to a scanned
  celle and walks there, drawing the route as a line on the floor.
- **Pathfinding** (shared by Walk to celle and Auto Mine): plans a route that goes
  around walls, cuts diagonally instead of zig-zagging, sprints and sprint-jumps on
  long straights, climbs ladders, and paths in segments toward far celler that are
  beyond render distance. Movement validation tightened so it stops trying jumps it
  can't make.
- **Celle ids are clickable**: left-click a celle id (in Celle Finder or Spiller
  Info) to copy it, right-click to pathfind and walk to it.
- **New hub genres**: Tracking and Quality of life, with the addons regrouped.
- **Auto Mine**: new mine area, climbs the ladders to get out, and restarts cleanly
  off the "will be resetting" chat warning. Auto-eat now also works during Walk to
  celle so it doesn't starve on long walks.

## 1.1.3

- **Auto Mine** addon: mines a fixed mine area on a set serpentine pattern,
  collects its own drops, auto-eats so it never starves, and recovers on its own
  when the mine resets and teleports you out. It never moves items itself: when
  full it walks to the Skraldespand, opens it and pings you to shift-click your
  junk in; when a pickaxe breaks it equips a hotbar spare or walks to the shop
  and pings you. Off by default.
- **Mod-brugere**: a small purple badge before other mod users' names (test).
- **HUD editor**: a settings gear in the hub opens an editor to drag every HUD
  (Celle, Rustnings-HUD, Item-log, PvP Mine) where you want it.
- PvP Mine drop timer now keeps counting down (and loops on reset) even before
  the sign is read.
- Item-log no longer reports a "new pickaxe" while you mine with one.
