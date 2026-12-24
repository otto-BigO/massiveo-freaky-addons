# Massiveo's Freaky Addons

En client side mod til Forge 1.8.9 og prison serveren FreakyVille. Tryk **B**
(eller skriv `/celler`) for at åbne vinduet. Alt kører på din egen klient.

## Installation

1. Installer Forge til Minecraft 1.8.9.
2. Hent jar filen fra [nyeste release](../../releases/latest) og læg den i din
   `mods`-mappe.
3. Start spillet. Auto-opdatering holder den opdateret (kan slås fra under
   tandhjulet).

## Funktioner

<details>
<summary><b>Vis alle</b></summary>

### Automatik

Det her spiller for dig. Det er slået fra som standard, og serveren kan give ban
for det. Du bruger det på eget ansvar.

- **Auto Mine**: miner et fast område, samler sit jern op, finder selv vej hen
  for at aflevere, spiser undervejs og bruger stiger.
- **Fast Mine**: graver med, mens du selv graver.
- **Auto Fish**: fisker i fiske-zoner.
- **Auto Crate**: åbner kasser så længe du har nøgler.
- **Farm Bot**: høster og planter igen.
- **Auto Følg**: går efter en anden spiller (`/følg <navn>`).
- **Auto Drop**: smider det ud du selv har valgt. Aldrig hakker.
- **Anti AFK**: små bevægelser med jævne mellemrum.

### Celler

- **Celle Scanner**: læser celle-skilte og viser hvilke der snart er ledige, på
  skærmen og gennem vægge. Faner til alarm, find en celle, dine egne celler og
  deling med de andre.
- **Celle Buyer**: køber cellen i det sekund den bliver ledig. Slået fra som
  standard, på eget ansvar.
- **Kister**: venstreklik en kiste for at sætte et ikon på den.

### Spillere

- **ESP**: spillere gennem vægge, farvet efter bande, vagt eller andre. Firkant,
  hjørner, kasse, omrids, glow eller kun figuren, med eller uden fyld. Også
  navneskilte, liv, rustning, streger og pile, og bokse om monstre, dyr og ting.
- **Spiller Info**: shift + højreklik en spiller for at se rustning,
  fortryllelser og celler. Virker også på spillere der er offline.
- **Spiller Logger**: viser hvor andre loggede af.
- **PvP Mine**: tid til drop, og alarm når nogen går ind.
- **Aim Assist**: hjælper sigtet. Slået fra som standard, på eget ansvar.
- **Kill effekter**: ti effekter når du slår nogen ihjel. Kun du kan se dem.

### Skærm

- **Freecam**: flyv rundt med kameraet mens du selv står stille.
- **Blok ESP**: de blokke du selv vælger gennem vægge, og ting på jorden.
- **Chest Alarm**: besked og lyd når en kiste bliver åbnet i chatten.
- **Item Log**: viser hvad du samler op og smider.
- **Rustning**: holdbarhed på skærmen, advarsel når den er lav, og forskelligt
  udseende på Protection 1 til 4.

Tandhjulet har sprog (dansk eller engelsk), farve, tekststørrelse, beskeder, opdatering og debug, og en HUD-editor hvor du
flytter det der står på skærmen.

</details>

Mod-id'et hedder stadig `cellescanner` internt, så gammel config og gamle
gemte filer bliver ved med at virke.

## Theme Studio

Et lille addon, hvor du laver dit eget udseende: menuen, boblerne, himlen,
blokkene, linjerne i verden, ikoner, skrift og lyde.

1. Tryk **B**, tandhjulet, **Udseende**, og hent **Theme Studio**. Genstart spillet.
2. Åbn det, og vælg et af de seks færdige temaer.
3. Tryk **Peg**, og klik i spillet på det, du vil rette.
4. Træk i det, eller ret farver og mål til højre. Ctrl+Z fortryder.
5. Tryk **Del** for at få en `.freaky`-fil. En ven åbner den under **Udseende**.

Gik det galt: hold Shift nede, mens du trykker **B**, eller skriv
`/celler tema nulstil`. Dit tema bliver liggende.

## Byg selv

```
./gradlew clean build
```

Kræver Java 8. Jar-filen lander i `build/libs`.

## Licens

Koden er udgivet under [MIT-licensen](LICENSE). 
