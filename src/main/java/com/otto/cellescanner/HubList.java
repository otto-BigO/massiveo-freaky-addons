package com.otto.cellescanner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Everything in the window, in the order it is shown. A label says what a
 * setting is; the hint is only there when the label cannot say it all.
 */
final class HubList {

    private static final int AUTO = 0, CELLER = 1, SPILLERE = 2, SKAERM = 3, GEAR = Hub.GEAR;

    private static List<Hub.Entry> entries;

    private HubList() {
    }

    static List<Hub.Entry> all() {
        if (entries == null) {
            entries = build();
        }
        return entries;
    }

    private static CelleConfig c() {
        return MassiveOsFreakyAddons.config;
    }

    private static List<Hub.Entry> build() {
        List<Hub.Entry> l = new ArrayList<Hub.Entry>();
        automatik(l);
        celler(l);
        spillere(l);
        skaerm(l);
        gear(l);
        return l;
    }

    // ------------------------------------------------------------ Automatik

    private static final String[] OUTLINES = {"Alt", "Blok og jern", "Intet"};
    private static final String[] TIMES = {"Nedtælling", "Klokkeslæt", "Begge"};
    private static final String[] STAFF = {"Advarsel", "Log af", "Ingenting"};
    private static final String[] IRON = {"Kun mit", "Mit og løst", "Nej"};

    private static void automatik(List<Hub.Entry> l) {
        l.add(new Hub.Entry(AUTO, "Auto Mine", () -> c().autoMineEnabled, CelleActions::toggleAutoMine)
                .status(HubList::mineStatus)
                .progress(AutoMine::progress)

                .tab("Mine")
                .with(whichMine())
                .with(new Hub.Field("Navn", 24, () -> mine().displayName(), HubList::renameMine))
                .with(new Hub.Button("Ny mine", () -> "Opret", HubList::newMine, true)
                        .hint("Guiden hjælper dig med at sætte den op."))
                .with(new Hub.Button("Guide", () -> "Start", MineGuide::start, true)
                        .hint("Viser dig de fire steder herunder, et ad gangen."))
                .with(pick("Område", () -> mine().areaSet, AutoMine::beginSetArea, HubList::clearArea)
                        .hint("Højreklik to modsatte hjørner af minen."))
                .with(pick("Hakke-skilt", () -> mine().shopSet,
                        () -> AutoMine.beginPick(AutoMine.PICK_SHOP, "skiltet hvor du køber hakker"),
                        () -> mine().clearShop())
                        .hint("Højreklik skiltet hvor du køber hakker."))
                .with(pick("Skraldespand", () -> mine().depositSet,
                        () -> AutoMine.beginPick(AutoMine.PICK_DEPOSIT, "skraldespanden"),
                        () -> mine().clearDeposit())
                        .hint("Ingen? Tryk x, så ryger skraldet på jorden."))
                .with(pick("Jern-sted", () -> mine().ironSet,
                        () -> AutoMine.beginPick(AutoMine.PICK_IRON, "stedet hvor jern afleveres"),
                        () -> mine().clearIron())
                        .hint("Er det en kiste, lægger den selv jernet i."))
                .with(sure("mine", "Slet denne mine", "Slet", HubList::deleteMine).when(() -> c().mineProfiles.size() > 1))

                .tab("Gravning")
                .with(new Hub.Choice("Saml jern", () -> IRON[iron()], d -> {
                    int v = wrap(iron() + d, 3);
                    c().autoMineCollectDrops = v != 2;
                    c().autoMineCollectLoose = v == 1;
                    c().save();
                }).hint("Løst jern: jern i minen som ingen står ved."))
                .with(new Hub.Choice("Afstand", () -> one(c().autoMineApproachDist),
                        d -> save(() -> c().autoMineApproachDist = step(c().autoMineApproachDist, d * 0.2, 1.5, 4.0)))
                        .hint("Hvor tæt den går på en blok. 2,7 er normalt."))
                .with(new Hub.Choice("Rækkevidde", () -> one(c().autoMineReach),
                        d -> save(() -> c().autoMineReach = step(c().autoMineReach, d * 0.1, 3.0, 4.5))))
                .with(flag("Grav op af huller", () -> c().autoMineSmartScaffold, v -> c().autoMineSmartScaffold = v))
                .with(flag("Menneskelig bevægelse", () -> c().autoMineHumanized, v -> {
                    c().autoMineHumanized = v;
                    HumanModel.reset();
                }).hint("Som Ottos egen optagelse. Fra: den gamle model."))
                .with(flag("Close mine", () -> c().autoMineClose, v -> c().autoMineClose = v)
                        .hint("Helt op ad blokken med shift, så det hele samles op."))
                .with(flag("Crazy mode", () -> c().autoMineCrazy, v -> c().autoMineCrazy = v)
                        .hint("Så hurtigt den kan. Ligner ikke et menneske."))
                .with(new Hub.Button("Smides ud", () -> c().dropList == null ? "Vælg" : c().dropList.size() + " ting",
                        () -> show(new GuiDropList()), false)
                        .hint("Samme liste som Auto Drop."))

                .tab("Hakke")
                .with(new Hub.Choice("Skift hakke", () -> percent() == 0 ? "Aldrig" : "Ved " + percent() + "%",
                        d -> save(() -> c().autoMinePickaxeMinPercent = between(percent() + d * 5, 0, 90)))
                        .hint("Ved ny hakke smides den gamle ud."))
                .with(flag("Træ", () -> c().autoMineUseWooden, v -> c().autoMineUseWooden = v))
                .with(flag("Sten", () -> c().autoMineUseStone, v -> c().autoMineUseStone = v))
                .with(flag("Jern", () -> c().autoMineUseIron, v -> c().autoMineUseIron = v))
                .with(flag("Guld", () -> c().autoMineUseGolden, v -> c().autoMineUseGolden = v))
                .with(flag("Diamant", () -> c().autoMineUseDiamond, v -> c().autoMineUseDiamond = v))

                .tab("Sikkerhed")
                .with(new Hub.Choice("Staff tæt på", () -> STAFF[staff()], d -> {
                    int v = wrap(staff() + d, 3);
                    c().autoMineStaffAlert = v != 2;
                    c().autoMineStaffDisconnect = v == 1;
                    c().save();
                }))
                .with(flag("Små pauser", () -> c().autoMineHumanizedDelays, v -> c().autoMineHumanizedDelays = v))
                .with(flag("Roligt sigte", () -> c().autoMineAimJitter, v -> c().autoMineAimJitter = v))
                .with(minutes(() -> c().autoMineStopMinutes, v -> c().autoMineStopMinutes = v))
                .with(amount("Stop ved jern", () -> c().autoMineStopIron, v -> c().autoMineStopIron = v)
                        .hint("Jern den har samlet, siden den blev tændt."))
                .with(new Hub.Choice("Fuld af jern", () -> on(c().autoMineFullLogOff) ? "Log af" : "Stop",
                        d -> save(() -> c().autoMineFullLogOff = !on(c().autoMineFullLogOff)))
                        .hint("Når der ikke er plads til mere, og ingen kiste."))

                .tab("Omrids")
                .with(new Hub.Choice("Vis", () -> OUTLINES[outline()],
                        d -> save(() -> c().autoMineOutline = wrap(outline() + d, OUTLINES.length))))
                .with(new Hub.Choice("Farver", () -> MineOverlay.inTheme() < 0 ? "Egne" : MineOverlay.THEMES[MineOverlay.inTheme()].name,
                        d -> {
                            int to = wrap(MineOverlay.inTheme() < 0 ? 0 : MineOverlay.inTheme() + d, MineOverlay.THEMES.length);
                            MineOverlay.THEMES[to].into(ThemeStore.own());
                            ThemeStore.changed();
                        }))
                .with(new Hub.Colours(new String[] {"Minen", "Blokken", "Graver", "Jern", "Ruten", "Opgivet"}, () -> {
                    MineOverlay.Colours t = MineOverlay.now(c());
                    return new int[] {ThemeKey.SWATCH.get(), t.area, t.goal, t.dig, t.iron, t.path, t.warn};
                }))
                .with(key(() -> MassiveOsFreakyAddons.autoMineKey)));

        l.add(new Hub.Entry(AUTO, "Fast Mine", () -> c().fastMineEnabled,
                () -> save(() -> c().fastMineEnabled = !c().fastMineEnabled))
                .about("Graver med, mens du selv graver."));
        l.add(new Hub.Entry(AUTO, "Auto Fish", () -> c().autoFishEnabled,
                () -> save(() -> c().autoFishEnabled = !c().autoFishEnabled))
                .also("fisker fiskestang")
                .status(() -> BotHud.live("Auto Fish"))
                .tab("Fiskeri")
                .with(new Hub.Choice("Kast igen efter", () -> seconds(c().autoFishCastTicks),
                        d -> save(() -> c().autoFishCastTicks = between(c().autoFishCastTicks + d * 5, 5, 100)))
                        .hint("Fra en fangst til næste kast."))
                .with(new Hub.Choice("Længste ventetid", () -> c().autoFishWaitSeconds + " s",
                        d -> save(() -> c().autoFishWaitSeconds = between(c().autoFishWaitSeconds + d * 5, 20, 90)))
                        .hint("Uden bid så længe kaster den igen."))
                .with(new Hub.Choice("Gem stang", () -> c().autoFishRodPercent == 0 ? "Aldrig" : "Ved " + c().autoFishRodPercent + "%",
                        d -> save(() -> c().autoFishRodPercent = between(c().autoFishRodPercent + d * 5, 0, 50)))
                        .hint("Tager den næste stang, før den her går i stykker."))
                .tab("Stop")
                .with(minutes(() -> c().autoFishStopMinutes, v -> c().autoFishStopMinutes = v))
                .with(amount("Stop ved fangster", () -> c().autoFishStopCount, v -> c().autoFishStopCount = v))
                .with(flag("Stop når tasken er fuld", () -> c().autoFishStopFull, v -> c().autoFishStopFull = v)));
        l.add(new Hub.Entry(AUTO, "Auto Crate", () -> c().autoCrateEnabled,
                () -> save(() -> c().autoCrateEnabled = !c().autoCrateEnabled))
                .also("kasser nøgler legend keys musik disc")
                .status(() -> BotHud.live("Auto Crate"))
                .with(new Hub.Choice("Pause mellem kasser", () -> seconds(c().autoCratePauseTicks),
                        d -> save(() -> c().autoCratePauseTicks = between(c().autoCratePauseTicks + d * 10, 0, 200))))
                .with(amount("Stop ved kasser", () -> c().autoCrateStopCount, v -> c().autoCrateStopCount = v))
                .with(flag("Stop når tasken er fuld", () -> c().autoCrateStopFull, v -> c().autoCrateStopFull = v))
                .with(new Hub.Note(() -> "Hold nøglen. Den henter selv flere af samme slags fra tasken.")));
        l.add(new Hub.Entry(AUTO, "Auto Armour", null, null)
                .also("armor rustning tag af på")
                .with(key(() -> MassiveOsFreakyAddons.autoArmourKey))
                .with(new Hub.Choice("Fart", () -> AutoArmour.SPEEDS[c().autoArmourSpeed],
                        d -> save(() -> c().autoArmourSpeed = between(c().autoArmourSpeed + d, 0, AutoArmour.SPEEDS.length - 1))))
                .with(new Hub.Choice("Tag på", () -> c().autoArmourOnOne ? "Én del" : "Alt",
                        d -> save(() -> c().autoArmourOnOne = !c().autoArmourOnOne)))
                .with(new Hub.Choice("Tag af", () -> c().autoArmourOffOne ? "Én del" : "Alt",
                        d -> save(() -> c().autoArmourOffOne = !c().autoArmourOffOne))
                        .hint("Én del: tryk igen for den næste."))
                .with(new Hub.Choice("Start med", () -> AutoArmour.ORDERS[c().autoArmourOrder],
                        d -> save(() -> c().autoArmourOrder = wrap(c().autoArmourOrder + d, AutoArmour.ORDERS.length))))
                .with(new Hub.Choice("Læg den i", () -> c().autoArmourToBag ? "Inventory" : "Hotbar",
                        d -> save(() -> c().autoArmourToBag = !c().autoArmourToBag))
                        .hint("Er hotbaren fuld, ryger den i inventory."))
                .with(flag("Tilbage til det du holdt", () -> c().autoArmourBack, v -> c().autoArmourBack = v))
                .with(flag("Vis besked", () -> c().autoArmourTell, v -> c().autoArmourTell = v))
                .with(new Hub.Note(() -> "Samme tast tager den på og af.")));
        l.add(new Hub.Entry(AUTO, "Farm Bot", () -> c().farmBotEnabled,
                () -> save(() -> c().farmBotEnabled = !c().farmBotEnabled))
                .also("høst hvede marker")
                .status(() -> BotHud.live("Farm Bot"))
                .tab("Høst")
                .with(flag("Hvede", () -> c().farmWheat, v -> c().farmWheat = v))
                .with(flag("Gulerødder", () -> c().farmCarrots, v -> c().farmCarrots = v))
                .with(flag("Kartofler", () -> c().farmPotatoes, v -> c().farmPotatoes = v))
                .with(flag("Nether wart", () -> c().farmWart, v -> c().farmWart = v))
                .with(flag("Plant igen", () -> c().farmReplant, v -> c().farmReplant = v))
                .with(flag("Saml op", () -> c().farmPickUp, v -> c().farmPickUp = v))
                .tab("Steder")
                .with(flag("Gå videre selv", () -> c().farmTravel, v -> c().farmTravel = v)
                        .hint("Går til næste sted, når der ikke er mere at høste."))
                .with(new Hub.Choice("Pause efter en runde", () -> FarmRound.pause() + " min",
                        d -> save(() -> c().farmPauseMinutes = between(FarmRound.pause() + d, 1, 120))))
                .with(button("Her hvor du står", "Tilføj", FarmRound::addHere)
                        .hint("Stil dig inde i cellen. Den skal bruge mindst to."))
                .with(new Hub.Items("Ingen steder endnu.", FarmRound::names, n -> "", "Fjern", FarmRound::remove))
                .tab("Stop")
                .with(minutes(() -> c().farmStopMinutes, v -> c().farmStopMinutes = v))
                .with(amount("Stop ved høstet", () -> c().farmStopCount, v -> c().farmStopCount = v))
                .with(flag("Stop når tasken er fuld", () -> c().farmStopFull, v -> c().farmStopFull = v)));

        l.add(new Hub.Entry(AUTO, "Auto Følg", AutoFollow::isActive, () -> {
            if (AutoFollow.isActive()) {
                AutoFollow.stop();
            } else {
                CelleActions.message("Skriv navnet på en spiller herunder.");
            }
        })
                .status(() -> AutoFollow.isActive() ? "Følger " + AutoFollow.getTargetName() : "")
                .with(new Hub.Field("Følg", 16, null, AutoFollow::start)
                        .hint("En spiller i nærheden. Eller skriv /følg i chatten."))
                .with(new Hub.Choice("Afstand", () -> c().followDistance + (c().followDistance == 1 ? " blok" : " blokke"),
                        d -> save(() -> c().followDistance = between(c().followDistance + d, 1, 6)))
                        .hint("Hvor tæt den går på."))
                .with(flag("Vis ruten", () -> c().pathLine, v -> c().pathLine = v)
                        .hint("En linje på jorden. Også Gå til celle."))
                .with(flag("Stop når en menu åbnes", () -> c().pathStopOnMenu, v -> c().pathStopOnMenu = v)
                        .hint("Ellers venter den. Også Gå til celle."))
                .with(flag("Stop når nogen slår dig", () -> c().pathStopOnHit, v -> c().pathStopOnHit = v)
                        .hint("Også Gå til celle.")));

        l.add(new Hub.Entry(AUTO, "Auto Drop", () -> c().autoTrashEnabled,
                () -> save(() -> c().autoTrashEnabled = !c().autoTrashEnabled))
                .also("skrald smid")
                .status(() -> !c().autoTrashEnabled ? ""
                        : c().dropList != null && c().dropList.isEmpty() ? "Listen er tom, så intet smides ud." : "Holder øje med tasken.")
                .with(new Hub.Button("Smides ud", () -> c().dropList == null ? "Vælg" : c().dropList.size() + " ting",
                        () -> show(new GuiDropList()), false)
                        .hint("Hakker bliver aldrig smidt.")));

        l.add(new Hub.Entry(AUTO, "Anti AFK", () -> c().antiAfkEnabled, CelleActions::toggleAntiAfk)
                .status(() -> BotHud.live("Anti AFK"))
                .with(new Hub.Choice("Hvert", () -> c().antiAfkIntervalSeconds + " s",
                        d -> CelleActions.adjustAntiAfkInterval(d * 5)))
                .with(new Hub.Toggle("Slå", () -> c().antiAfkSwing, CelleActions::toggleAntiAfkSwing))
                .with(new Hub.Toggle("Kig til siden", () -> c().antiAfkRotate, CelleActions::toggleAntiAfkRotate))
                .with(new Hub.Toggle("Hop", () -> c().antiAfkJump, CelleActions::toggleAntiAfkJump))
                .with(new Hub.Toggle("Skridt til siden", () -> c().antiAfkStrafe, CelleActions::toggleAntiAfkStrafe)));
    }

    // ------------------------------------------------------------ Celler

    private static void celler(List<Hub.Entry> l) {
        l.add(new Hub.Entry(CELLER, "Celle Scanner", () -> c().enabled, CelleActions::toggleEnabled)
                .also("finder alarm special bot mine celler")

                .tab("Liste")
                .with(new Hub.Choice("Tid fra", () -> hours(c().minHours), d -> CelleActions.adjustMinHours(d * five())))
                .with(new Hub.Choice("Tid til", () -> hours(c().maxHours), d -> CelleActions.adjustMaxHours(d * five())))
                .with(new Hub.Choice("Blok", () -> c().celleBlock.isEmpty() ? "Alle" : c().celleBlock, d -> save(() -> {
                    List<String> all = new ArrayList<String>(CellePositions.blocks());
                    all.add(0, "");
                    c().celleBlock = all.get(wrap(Math.max(0, all.indexOf(c().celleBlock)) + d, all.size()));
                })))
                .with(flag("Skjul ledige", () -> c().hideBuyableCeller, v -> c().hideBuyableCeller = v))
                .with(new Hub.Choice("Linjer", () -> String.valueOf(c().maxHudEntries), CelleActions::adjustMaxHudEntries))
                .with(button("Placering", "Flyt", CelleActions::openMover))
                .with(sure("forget", "Glem alle celler", "Glem", CelleActions::clearCache)
                        .hint("Alt den har fundet og gemt. Dine egne lister bliver."))

                .tab("Visning")
                .with(flag("Vis ejer", () -> c().showOwner, v -> c().showOwner = v))
                .with(flag("Vis status", () -> c().showStatusTag, v -> c().showStatusTag = v))
                .with(flag("Vis afstand", () -> c().showDistance, v -> c().showDistance = v))
                .with(flag("Vis sekunder", () -> c().showSeconds, v -> c().showSeconds = v))
                .with(new Hub.Choice("Vis tid som", () -> TIMES[c().celleTime], d -> save(() -> c().celleTime = wrap(c().celleTime + d, 3))))
                .with(flag("Vis kasser", () -> c().espEnabled, v -> c().espEnabled = v))
                .with(flag("Navn over kassen", () -> c().espLabels, v -> c().espLabels = v).when(() -> c().espEnabled))
                .with(new Hub.Choice("Afstand", () -> Math.round(c().espMaxDistance) + " m",
                        d -> save(() -> c().espMaxDistance = Math.max(16, Math.min(512, c().espMaxDistance + d * 16))))
                        .when(() -> c().espEnabled))

                .tab("Alarm")
                .with(flag("Alarm før den er ledig", () -> c().celleExpiryAlertsEnabled,
                        v -> c().celleExpiryAlertsEnabled = v))
                .with(flag("Alle på listen", () -> c().celleAlarmAll, v -> c().celleAlarmAll = v)
                        .hint("En boble 2 minutter før. Ellers kun dem du følger.").when(() -> c().celleExpiryAlertsEnabled))
                .with(flag("2 minutter", () -> c().alert2mEnabled, v -> c().alert2mEnabled = v).when(() -> c().celleExpiryAlertsEnabled))
                .with(flag("1 minut", () -> c().alert1mEnabled, v -> c().alert1mEnabled = v).when(() -> c().celleExpiryAlertsEnabled))
                .with(flag("30 sekunder", () -> c().alert30sEnabled, v -> c().alert30sEnabled = v).when(() -> c().celleExpiryAlertsEnabled))
                .with(flag("Nedtælling fra 10", () -> c().alert10sEnabled, v -> c().alert10sEnabled = v).when(() -> c().celleExpiryAlertsEnabled))
                .with(new Hub.Field("Følg celle", 64, null, CelleActions::addSpecialCelle)
                        .hint("Den bliver altid vist, og har sin egen alarm."))
                .with(new Hub.Items("Du følger ingen celler.", () -> c().specialCelleIds, id -> "", "Fjern",
                        CelleActions::removeSpecialCelle))

                .tab("Find")
                .with(new Hub.Field("Find celle", 64, null, CelleActions::setFinderTarget))
                .with(new Hub.Note(() -> {
                    String s = CelleFinder.describeTarget(Minecraft.getMinecraft());
                    return s == null ? "" : s.replace("Finder: ", "");
                }).when(CelleFinder::hasTarget))
                .with(new Hub.Button("Gå derhen", () -> "Gå", () -> CelleActions.walkToCelle(CelleFinder.getTarget()), true)
                        .when(CelleFinder::hasTarget))
                .with(button("Stop", "Stop", CelleActions::clearFinderTarget).when(CelleFinder::hasTarget))
                .with(new Hub.Items("Ingen celler er scannet endnu.", () -> CellePositions.recentIds(12), id -> "", "Find",
                        CelleActions::setFinderTarget))

                .tab("Mine")
                .with(flag("Vis mine gennem vægge", () -> c().mineCellerEspEnabled, v -> c().mineCellerEspEnabled = v))
                .with(flag("Sig til før de løber ud", () -> c().myCelleWarn, v -> c().myCelleWarn = v)
                        .hint("24 og 3 timer før. Så du når at betale."))
                .with(button("Hent fra serveren", "Hent", CelleActions::fetchMyCeller).hint("Skriver /ce find for dig."))
                .with(new Hub.Field("Tilføj", 64, null, CelleActions::addMyCelle))
                .with(sure("mine-celler", "Ryd listen", "Ryd", CelleActions::clearMyCeller).when(() -> !c().myCelleIds.isEmpty()))
                .with(new Hub.Items("Ingen celler endnu.", () -> c().myCelleIds, HubList::mine, "Find",
                        CelleActions::setFinderTarget)));

        l.add(new Hub.Entry(CELLER, "Celle Buyer", () -> c().celleBuyerEnabled,
                () -> save(() -> c().celleBuyerEnabled = !c().celleBuyerEnabled))
                .status(() -> c().celleBuyerEnabled && c().celleBuyerUseWhitelist && picks().isEmpty()
                        ? "Listen er tom, så den køber ingenting." : "")
                .tab("Celler")
                .with(flag("Kun fra listen", () -> c().celleBuyerUseWhitelist, v -> c().celleBuyerUseWhitelist = v))
                .with(new Hub.Field("Tilføj", 64, null, id -> {
                    if (!CelleBuyer.addToWhitelist(c(), id)) {
                        CelleActions.message(CelleBuyer.normalizeId(id) + " er allerede på listen.");
                    }
                }))
                .with(sure("buyer", "Ryd listen", "Ryd", () -> save(() -> picks().clear())).when(() -> !picks().isEmpty()))
                .with(new Hub.Items("Listen er tom.", HubList::picks, HubList::unseen, "Fjern",
                        id -> CelleBuyer.removeFromWhitelist(c(), id)))

                .tab("Køb")
                .with(flag("Kun sikre tider", () -> c().celleBuyerOnlyConfirmed, v -> c().celleBuyerOnlyConfirmed = v)
                        .hint("Kun celler hvor tiden er læst på skiltet."))
                .with(flag("Skjult sigte", () -> c().celleBuyerSilentAim, v -> c().celleBuyerSilentAim = v)
                        .hint("Kameraet drejer ikke med."))
                .with(flag("Lang rækkevidde", () -> c().celleBuyerExtendedReach, v -> c().celleBuyerExtendedReach = v))
                .with(new Hub.Choice("Rækkevidde", () -> one(c().celleBuyerReach),
                        d -> save(() -> c().celleBuyerReach = (float) step(c().celleBuyerReach, d * 0.1,
                                CelleBuyer.VANILLA_REACH, CelleBuyer.MAX_REACH)))
                        .when(() -> c().celleBuyerExtendedReach))
                .with(new Hub.Choice("Gør klar", () -> c().celleBuyerArmSeconds + " s før",
                        d -> save(() -> c().celleBuyerArmSeconds = between(c().celleBuyerArmSeconds + d * 5, 5, 600))))
                .with(new Hub.Choice("Første klik", () -> c().celleBuyerPreClickMs + " ms før",
                        d -> save(() -> c().celleBuyerPreClickMs = between(c().celleBuyerPreClickMs + d * 50, 0, 1000))))
                .with(new Hub.Choice("Mellem klik", () -> c().celleBuyerClickIntervalMs + " ms",
                        d -> save(() -> c().celleBuyerClickIntervalMs = between(c().celleBuyerClickIntervalMs + d * 10, 50, 500)))));
    }

    // ------------------------------------------------------------ Spillere

    private static final String[] ESP_MODES = {"2D", "Corners", "3D", "Outline", "Glow", "Figure"};
    private static final String[] ESP_NAMES = {"Firkant", "Hjørner", "Kasse", "Omrids", "Glow", "Figur"};

    private static void spillere(List<Hub.Entry> l) {
        l.add(new Hub.Entry(SPILLERE, "ESP", () -> c().espAddonEnabled, CelleActions::toggleEspAddon)
                .also("navne nametag venner vagt")
                .status(() -> c().espAddonEnabled && !c().espAllPlayers ? "Viser kun venner og vagter." : "")

                .tab("Spillere")
                .with(flag("Alle spillere", () -> c().espAllPlayers, v -> c().espAllPlayers = v)
                        .hint("Ellers kun dine venner og vagter."))
                .with(new Hub.Choice("Form", () -> ESP_NAMES[espMode()],
                        d -> save(() -> c().espMode = ESP_MODES[wrap(espMode() + d, ESP_MODES.length)])))
                .with(flag("Fyld", () -> c().espFill, v -> c().espFill = v)
                        .hint("Farve inden i formen. Fra: kun stregen.").when(() -> espMode() < 4))
                .with(glowColour().when(() -> espMode() == 4))
                .with(flag("Figur gennem vægge", () -> c().espChams, v -> c().espChams = v)
                        .hint("Skinnet, sammen med den form du har valgt.").when(() -> espMode() < 4))
                .with(flag("Rustning", () -> c().espArmor, v -> c().espArmor = v))
                .with(flag("Streger", () -> c().espTracers, v -> c().espTracers = v))
                .with(flag("Pile i kanten", () -> c().espArrows, v -> c().espArrows = v))
                .with(flag("Rød når de bliver ramt", () -> c().espHurtFlash, v -> c().espHurtFlash = v))

                .tab("Navne")
                .with(flag("Navneskilte", () -> c().playerEspEnabled, v -> c().playerEspEnabled = v))
                .with(flag("Vis altid navneskilt", () -> c().nameEspAlways, v -> c().nameEspAlways = v)
                        .hint("Også når de sniger."))
                .with(flag("Nem at læse", () -> c().nameEspSolid, v -> c().nameEspSolid = v)
                        .hint("Lidt mørkere baggrund."))
                .with(flag("Gennem vægge", () -> c().nameEspThroughWalls, v -> c().nameEspThroughWalls = v)
                        .when(HubList::names))
                .with(flag("Farver", () -> c().nameEspColorByRelation, v -> c().nameEspColorByRelation = v)
                        .hint("Efter venner, vagt og andre.").when(HubList::names))
                .with(flag("Kun venner og vagter", () -> c().nameEspOnlyKnown, v -> c().nameEspOnlyKnown = v)
                        .when(HubList::names))
                .with(new Hub.Choice("Størrelse langt væk", () -> String.valueOf(21 - c().nameEspScaleDivisor / 2),
                        d -> save(() -> c().nameEspScaleDivisor = between(c().nameEspScaleDivisor - d * 2, 2, 40)))
                        .when(HubList::names))
                .with(new Hub.Choice("Afstand", () -> c().nameEspMaxDistance == 0 ? "Alle" : c().nameEspMaxDistance + " m",
                        d -> save(() -> c().nameEspMaxDistance = between(c().nameEspMaxDistance + d * 16, 0, 256)))
                        .when(HubList::names))

                .tab("Andet")
                .with(flag("Monstre", () -> c().espMobs, v -> c().espMobs = v))
                .with(flag("Dyr", () -> c().espAnimals, v -> c().espAnimals = v))
                .with(flag("Ting på jorden", () -> c().espItems, v -> c().espItems = v))
                .with(flag("Navne", () -> c().espOtherNames, v -> c().espOtherNames = v).when(HubList::others))
                .with(new Hub.Choice("Afstand", () -> c().espOtherRange + " m",
                        d -> save(() -> c().espOtherRange = between(c().espOtherRange + d * 8, 8, 128)))
                        .when(HubList::others)));

        l.add(new Hub.Entry(SPILLERE, "Venner", null, null)
                .also("friends ven esp aim assist 3d skin")
                .status(() -> c().bandeMembers.size() + " på listen")
                .with(new Hub.Field("Tilføj ven", 32, null, CelleActions::addBandeMember))
                .with(new Hub.Button("Se dem i 3D", () -> "Åbn", () -> show(new GuiFriends()), false))
                .with(new Hub.Items("Ingen på listen.", () -> c().bandeMembers, n -> "", "Fjern",
                        CelleActions::removeBandeMember))
                .with(sure("venner", "Ryd listen", "Ryd", CelleActions::clearBandeMembers).when(() -> !c().bandeMembers.isEmpty()))
                .with(new Hub.Note(() -> "Aim Assist rammer dem aldrig, og ESP giver dem deres egen farve.")));

        l.add(new Hub.Entry(SPILLERE, "Spiller Info", () -> on(c().playerInfoEnabled), CelleActions::togglePlayerInfo)
                .with(new Hub.Field("Spillernavn", 16, null, HubList::playerInfo))
                .with(flag("Kun boble", () -> c().playerInfoBubble, v -> c().playerInfoBubble = v)
                        .hint("En boble i hjørnet i stedet for det store vindue.").when(() -> c().toastsEnabled))
                .with(new Hub.Note(() -> on(c().playerInfoEnabled) ? "Eller shift + højreklik en spiller."
                        : "Slå til for at bruge shift + højreklik.")));

        l.add(new Hub.Entry(SPILLERE, "Staff", null, null)
                .also("vagt vagter officer moderator admin guards")
                .status(() -> StaffList.INSTANCE.size() + " på listen")
                .tab("Liste")
                .with(new Hub.Field("Tilføj", 16, null, StaffWatch::add))
                .with(new Hub.Items("Ingen på listen.", StaffWatch::names, StaffWatch::note, "Fjern",
                        StaffList.INSTANCE::remove))
                .tab("Fjernet")
                .with(new Hub.Items("Ingen endnu.", StaffWatch::gone, StaffWatch::note, "Tilbage",
                        StaffList.INSTANCE::add))
                .tab("Automatisk")
                .with(flag("Find dem i chatten", () -> c().staffAuto, v -> c().staffAuto = v)
                        .hint("Rangen foran navnet. Også dem der siger op."))
                .with(flag("Sig til", () -> c().staffTell, v -> c().staffTell = v)
                        .hint("En boble når der er en ny, eller en siger op."))
                .with(button("Fra hjemmesiden", "Indsæt", StaffWatch::paste))
                .with(new Hub.Note(() -> "Log ind på freakyville.dk, åbn Vagter eller Staff, tryk Ctrl+A og Ctrl+C, og så Indsæt.")));

        l.add(new Hub.Entry(SPILLERE, "Spiller Logger", () -> c().playerLoggerEnabled,
                () -> save(() -> c().playerLoggerEnabled = !c().playerLoggerEnabled))
                .with(new Hub.Note(() -> "Viser hvor andre loggede af."))
                .with(new Hub.Choice("Vis i", () -> keep(), d -> save(() -> c().loggerKeepMinutes = KEEP[wrap(keepIndex() + d, KEEP.length)])))
                .with(flag("Når de kommer igen", () -> c().loggerBack, v -> c().loggerBack = v)
                        .hint("En boble, og hvor længe de var væk."))
                .with(flag("Lyd når de kommer igen", () -> c().loggerSound, v -> c().loggerSound = v)
                        .hint("Når du står tæt på figuren eller kigger på den."))
                .with(flag("Når nogen logger af", () -> c().loggerLeft, v -> c().loggerLeft = v)
                        .hint("En boble med navn og afstand."))
                .with(new Hub.Items("Ingen har logget af.", PlayerLogger::names, PlayerLogger::note, "Fjern", PlayerLogger::forget))
                .with(sure("logouts", "Ryd listen", "Ryd", PlayerLogger::clearLogouts).when(() -> PlayerLogger.markerCount() > 0)));

        l.add(new Hub.Entry(SPILLERE, "Mod-brugere", () -> c().modSignalFind,
                () -> save(() -> c().modSignalFind = !c().modSignalFind))
                .also("freaky andre brugere skin signal")
                .with(new Hub.Note(() -> "Ser hvem i nærheden der også har modden."))
                .with(flag("Vis mig for andre", () -> c().modSignalSend, v -> {
                            c().modSignalSend = v;
                            c().modSignalTold = true;
                        })
                        .hint("Blinker et bukseben på dit skin kort."))
                .with(flag("Mærke over hovedet", () -> c().modSignalTag, v -> c().modSignalTag = v))
                .with(new Hub.Items("Ingen fundet endnu.", ModSignal::users, ModSignal::note, "Glem", ModSignal::forget)));

        l.add(new Hub.Entry(SPILLERE, "Hjerter", () -> c().heartsEnabled,
                () -> save(() -> c().heartsEnabled = !c().heartsEnabled))
                .also("hjerter health bar liv")
                .with(new Hub.Note(() -> "Hjerter over spillerne, som din egen livsbar."))
                .with(new Hub.Choice("Afstand", () -> c().heartsRange + " blokke",
                        d -> save(() -> c().heartsRange = between(c().heartsRange + d * 8, 8, 64))))
                .with(flag("Tal ved siden af", () -> c().heartsNumber, v -> c().heartsNumber = v))
                .with(flag("Gennem vægge", () -> c().heartsThroughWalls, v -> c().heartsThroughWalls = v)));

        l.add(new Hub.Entry(SPILLERE, "PvP Mine", () -> c().pvpMineEnabled, CelleActions::togglePvpMine)
                .with(new Hub.Note(() -> "Tid til drop, og hvem der er derinde."))
                .with(flag("Alarm når nogen går ind", () -> c().pvpMineAlert, v -> c().pvpMineAlert = v)));

        l.add(new Hub.Entry(SPILLERE, "Aim Assist", () -> c().aimAssistEnabled,
                () -> save(() -> c().aimAssistEnabled = !c().aimAssistEnabled))
                .tab("Sigte")
                .with(new Hub.Choice("Styrke", () -> c().aimAssistStrength + "%",
                        d -> save(() -> c().aimAssistStrength = between(c().aimAssistStrength + d * 5, 5, 100))))
                .with(new Hub.Choice("Afstand", () -> one(c().aimAssistRange),
                        d -> save(() -> c().aimAssistRange = step(c().aimAssistRange, d * 0.2, 3.0, 6.0))))
                .with(new Hub.Choice("Synsfelt", () -> c().aimAssistFov + "°",
                        d -> save(() -> c().aimAssistFov = between(c().aimAssistFov + d * 10, 20, 180))))
                .with(flag("Op og ned", () -> c().aimAssistVertical, v -> c().aimAssistVertical = v))
                .with(flag("Gennem vægge", () -> c().aimAssistThroughWalls, v -> c().aimAssistThroughWalls = v)
                        .hint("Låser også på nogen bag en væg."))
                .with(new Hub.Choice("Vis hvem den er på", () -> AimAssist.MARKS[c().aimAssistMark],
                        d -> save(() -> c().aimAssistMark = wrap(c().aimAssistMark + d, AimAssist.MARKS.length)))
                        .hint("Også gennem vægge."))
                .with(flag("Reach-cirkel", () -> c().aimAssistRing, v -> c().aimAssistRing = v)
                        .hint("Cirkel på jorden. Grøn når den er på nogen."))
                .with(key(() -> MassiveOsFreakyAddons.aimAssistKey))
                .tab("Hvornår")
                .with(flag("Kun når du klikker", () -> c().aimAssistOnlyClicking, v -> c().aimAssistOnlyClicking = v))
                .with(flag("Kun sværd og økse", () -> c().aimAssistWeaponOnly, v -> c().aimAssistWeaponOnly = v))
                .with(flag("Spillere", () -> c().aimAssistPlayers, v -> c().aimAssistPlayers = v))
                .with(flag("Monstre", () -> c().aimAssistMobs, v -> c().aimAssistMobs = v))
                .with(new Hub.Note(() -> "Låser aldrig på dine venner. Listen er under Venner."))
                .tab("Klik")
                .with(flag("Click assist", () -> c().aimAssistClicks, v -> c().aimAssistClicks = v)
                        .hint("Klikker med, når du klikker og sigtet er på dem."))
                .with(new Hub.Choice("Klik i sekundet", () -> String.valueOf(c().aimAssistCps),
                        d -> save(() -> c().aimAssistCps = Math.max(1, c().aimAssistCps + d
                                * (c().aimAssistCps + Math.min(d, 0) < 20 ? 1 : c().aimAssistCps + Math.min(d, 0) < 100 ? 5 : 20))))
                        .when(() -> c().aimAssistClicks))
                .with(flag("W-tap efter et hit", () -> c().aimAssistWTap, v -> c().aimAssistWTap = v))
                .with(flag("Block-hit", () -> c().aimAssistBlockHit, v -> c().aimAssistBlockHit = v)
                        .hint("Blokerer kort med sværdet efter et hit."))
                .with(flag("Block når de slår", () -> c().aimAssistBlockWhenHit, v -> c().aimAssistBlockWhenHit = v)
                        .when(() -> c().aimAssistBlockHit)));

        l.add(new Hub.Entry(SPILLERE, "Kill effekter", () -> c().killFxEnabled,
                () -> save(() -> c().killFxEnabled = !c().killFxEnabled))
                .also("effects")
                .with(new Hub.Choice("Effekt", () -> KillEffects.MODES[c().killFxMode],
                        d -> save(() -> c().killFxMode = wrap(c().killFxMode + d, KillEffects.MODES.length))))
                .with(new Hub.Button("Prøv den", () -> "Vis", KillEffects::test, true))
                .with(new Hub.Choice("Mængde", () -> c().killFxAmount + "%",
                        d -> save(() -> c().killFxAmount = between(c().killFxAmount + d * 25, 25, 150))))
                .with(flag("Lyd", () -> c().killFxSound, v -> c().killFxSound = v))
                .with(flag("Navn på skærmen", () -> c().killFxBanner, v -> c().killFxBanner = v))
                .with(flag("Ryst skærmen", () -> c().killFxShake, v -> c().killFxShake = v)));
    }

    // ------------------------------------------------------------ Skærm

    private static final String[] PICKS = {"Shift + klik", "Klik", "Intet"};
    private static final String[] GLIDES = {"Fra", "Lidt", "Meget"};

    private static void skaerm(List<Hub.Entry> l) {
        l.add(new Hub.Entry(SKAERM, "Freecam", Freecam.INSTANCE::isActive, CelleActions::toggleFreecam)
                .with(new Hub.Choice("Fart", () -> one(c().freecamSpeed),
                        d -> save(() -> c().freecamSpeed = step(c().freecamSpeed, d * 0.5, 0.5, Freecam.MAX_SPEED)))
                        .hint("Musehjulet ændrer den, mens du flyver."))
                .with(new Hub.Choice("Glid", () -> GLIDES[c().freecamGlide],
                        d -> save(() -> c().freecamGlide = wrap(c().freecamGlide + d, GLIDES.length)))
                        .hint("Hvor blødt den starter og stopper."))
                .with(flag("Flyv hvor du kigger", () -> c().freecamFollowLook, v -> c().freecamFollowLook = v)
                        .hint("Slået fra holder W højden."))
                .with(flag("Bots kører videre", () -> c().freecamBots, v -> c().freecamBots = v)
                        .hint("Auto Mine og de andre går videre, mens du flyver."))
                .with(key(() -> MassiveOsFreakyAddons.freecamKey)));

        l.add(new Hub.Entry(SKAERM, "Blok ESP", () -> c().blockEspEnabled,
                () -> save(() -> c().blockEspEnabled = !c().blockEspEnabled))
                .also("kister malm")
                .with(button("Blokke", "Vælg", () -> show(new GuiBlockEsp())))
                .with(new Hub.Choice("Afstand", () -> c().blockEspRadius + " m",
                        d -> save(() -> c().blockEspRadius = between(c().blockEspRadius + d * 16, 16, 128))))
                .with(flag("Ting på jorden", () -> c().blockEspItems, v -> c().blockEspItems = v))
                .with(flag("Navne", () -> c().blockEspLabels, v -> c().blockEspLabels = v))
                .with(flag("Streger", () -> c().blockEspTracers, v -> c().blockEspTracers = v)));

        l.add(new Hub.Entry(SKAERM, "Kister", () -> c().chestOrganizerEnabled,
                () -> save(() -> c().chestOrganizerEnabled = !c().chestOrganizerEnabled))
                .also("kiste organisering ikon")
                .with(new Hub.Choice("Vælg ikon med", () -> PICKS[c().chestPick],
                        d -> save(() -> c().chestPick = wrap(c().chestPick + d, PICKS.length)))
                        .hint("Ikonerne vises altid. Andre klik virker som normalt.")));

        l.add(new Hub.Entry(SKAERM, "Chest Alarm", () -> c().chestAlarmEnabled, CelleActions::toggleChestAlarm)
                .with(flag("Besked", () -> c().chestAlarmToast, v -> c().chestAlarmToast = v))
                .with(flag("Lyd", () -> c().chestAlarmSound, v -> c().chestAlarmSound = v))
                .with(new Hub.Field("Ord i chatten", 64, () -> c().chestAlarmKeyword, CelleActions::setChestAlarmKeyword))
                .with(new Hub.Button("Prøv den", () -> "Vis", CelleActions::testChestAlarm, true)));

        l.add(new Hub.Entry(SKAERM, "Item Log", () -> on(c().itemPickupEnabled), CelleActions::toggleItemPickup)
                .about("Viser hvad du samler op og smider."));

        l.add(new Hub.Entry(SKAERM, "Big Items", () -> c().bigItemsEnabled,
                () -> save(() -> c().bigItemsEnabled = !c().bigItemsEnabled))
                .also("store items drops hoveder diamant kæmpe rustning armour sværd liste")
                .about("Det gode på jorden vises større, så du ikke går forbi det.")
                .with(new Hub.Choice("Størrelse", () -> c().bigItemsSize + "x",
                        d -> save(() -> c().bigItemsSize = between(c().bigItemsSize + d, BigItems.LEAST, BigItems.MOST))))
                .with(flag("Spillerhoveder", () -> c().bigItemsHeads, v -> c().bigItemsHeads = v))
                .with(flag("Diamantblokke", () -> c().bigItemsDiamond, v -> c().bigItemsDiamond = v))
                .with(flag("Enchanted rustning", () -> c().bigItemsArmour, v -> c().bigItemsArmour = v))
                .with(flag("Enchanted sværd", () -> c().bigItemsSwords, v -> c().bigItemsSwords = v))
                .with(new Hub.Button("Dine egne", () -> c().bigItemsList.isEmpty() ? "Vælg" : c().bigItemsList.size() + " ting",
                        () -> show(new GuiBigItems()), false)
                        .hint("Alle items i spillet, også med bestemte enchants.")));

        l.add(new Hub.Entry(SKAERM, "Bot-HUD", () -> c().botHudEnabled,
                () -> save(() -> c().botHudEnabled = !c().botHudEnabled))
                .also("bots status auto mine farm")
                .about("Viser hvilke bots der kører, og hvad de laver. Træk den, mens menuen er åben."));

        l.add(new Hub.Entry(SKAERM, "Rustning", () -> c().armorHudEnabled, CelleActions::toggleArmorHud)
                .also("armour hud skins")
                .with(new Hub.Choice("Advar under", () -> c().armorHudWarnPercent + "%",
                        d -> CelleActions.adjustArmorHudWarn(d * 5)))
                .with(flag("Skins efter Protection", () -> c().armorSkinsEnabled, v -> c().armorSkinsEnabled = v)
                        .hint("Så du kan se forskel på P1 til P4."))
                .with(button("Udseende", "Vælg", CelleActions::openArmorSkins)));
    }

    // ------------------------------------------------------------ Opsætning

    private static final String[] SOUNDS = {"note.pling", "random.levelup", "random.orb", "random.click"};
    private static final String[] SOUND_NAMES = {"Pling", "Level op", "Erfaring", "Klik"};

    private static final String[] SIZES = {"Lille", "Normal", "Stor"};
    private static final int[] KEEP = {15, 60, 180, 720};

    private static int keepIndex() {
        for (int i = 0; i < KEEP.length; i++) {
            if (KEEP[i] >= c().loggerKeepMinutes) {
                return i;
            }
        }
        return KEEP.length - 1;
    }

    private static String keep() {
        int m = KEEP[keepIndex()];
        return m < 60 ? m + " min" : m / 60 + (m == 60 ? " time" : " timer");
    }

    private static void gear(List<Hub.Entry> l) {
        l.add(new Hub.Entry(GEAR, "Udseende", null, null)
                .also("tema farve hud gui sprog language del fil freaky")
                .with(new Hub.Look(ThemeOpen::look, ThemeOpen::about).when(ThemeOpen::waiting))
                .with(new Hub.Toggle("Behold resten af mit", ThemeOpen::over, ThemeOpen::flipOver).when(ThemeOpen::partial)
                        .hint("Kun det, der er i filen, bliver skiftet."))
                .with(new Hub.Toggle("Flyt også mine bokse", ThemeOpen::screen, ThemeOpen::flipScreen).when(ThemeOpen::moves)
                        .hint("Bobler og guide, hvor temaet har dem."))
                .with(button("Tag temaet i brug", "Brug", ThemeOpen::take).when(ThemeOpen::waiting)
                        .hint("Dine egne temaer bliver, som de er."))
                .with(button("Vil ikke have det", "Luk", ThemeOpen::drop).when(ThemeOpen::waiting))
                .with(new Hub.Choice("Sprog / Language", () -> Lang.english() ? "English" : "Dansk",
                        d -> save(() -> c().language = Lang.english() ? "da" : "en")))
                .with(whichTheme())
                .with(new Hub.Button("Skarpe blokke", () -> "Anvend", BlocksGl::sharpen, false)
                        .hint("Spillet står stille i 3 sekunder.").when(() -> BlocksGl.coarse() > 0))
                .with(new Hub.Button("Theme Studio", StudioAddon::text, StudioAddon::press, false)
                        .hint("Flyt og farv alting. Et lille addon, der hentes for sig."))
                .with(button("Peg på noget", "Peg", () -> StudioAddon.point.run()).when(() -> StudioAddon.point != null)
                        .hint("Klik på noget i spillet, og ret det."))
                .with(new Hub.Button("Tema fra en ven", () -> ThemeOpen.busy() ? "Vent" : "Åbn", ThemeOpen::ask, false)
                        .hint("En .freaky-fil. Du ser den, før den bliver brugt."))
                .with(new Hub.Items("", ThemeOpen::loose, s -> "", "Åbn", ThemeOpen::loose).when(() -> !ThemeOpen.loose().isEmpty()))
                .with(new Hub.Choice("Farve", () -> accent() < 0 ? "Egen" : Style.PRESET_NAMES[accent()],
                        d -> ThemeStore.set(ThemeKey.ACCENT, Style.PRESETS[
                                accent() < 0 ? 0 : wrap(accent() + d, Style.PRESETS.length)])))
                .with(new Hub.Choice("Baggrund", () -> ThemeKey.OPACITY.get() + "%",
                        d -> ThemeStore.set(ThemeKey.OPACITY,
                                (int) Math.round(step(ThemeKey.OPACITY.get() / 100.0, d * 0.1, 0.5, 1.0) * 100))))
                .with(new Hub.Choice("Tekst", () -> SIZES[c().hubSize],
                        d -> save(() -> c().hubSize = wrap(c().hubSize + d, SIZES.length))))
                .with(flag("Animationer", () -> c().hubMotion, v -> c().hubMotion = v))
                .with(flag("Vis hvad der er slået til", () -> c().hubShowActive, v -> c().hubShowActive = v)
                        .hint("En liste til højre for menuen."))
                .with(flag("Skjul chat og scoreboard", () -> c().hubFocus, v -> c().hubFocus = v)
                        .hint("Mens menuen er åben."))
                .with(button("Bokse på skærmen", "Flyt", CelleActions::openHudEditor)
                        .hint("Eller træk dem mens menuen er åben."))
                .with(button("Placering", "Nulstil", CelleActions::resetHudPlaces)
                        .hint("Alle bokse tilbage hvor de startede.")));

        l.add(new Hub.Entry(GEAR, "Profiler", null, null)
                .also("profil skift tast")
                .with(new Hub.Note(() -> c().profile.isEmpty() ? "Gem det du har slået til og fra under et navn. Skift med P."
                        : "Du bruger " + c().profile + ". Skift med P."))
                .with(new Hub.Field("Gem som", 16, null, Profiles::save).hint("Skriv et navn og tryk Enter."))
                .with(button("Gem ændringer", "Gem", () -> Profiles.save(c().profile)).when(() -> !c().profile.isEmpty()))
                .with(new Hub.Items("Ingen profiler endnu.", Profiles::names, n -> n.equals(c().profile) ? "i brug" : "", "Brug",
                        Profiles::use))
                .with(sure("profil", "Slet profilen", "Slet", () -> Profiles.delete(c().profile)).when(() -> !c().profile.isEmpty())
                        .hint("Bots som Auto Mine bliver aldrig slået til af en profil.")));

        l.add(new Hub.Entry(GEAR, "Beskeder", () -> c().toastsEnabled,
                () -> save(() -> c().toastsEnabled = !c().toastsEnabled))
                .also("lyd notifikation")
                .with(new Hub.Note(() -> "Bobler nederst til højre. Slået fra kommer de i chatten."))
                .with(new Hub.Choice("Alarm-lyd", () -> SOUND_NAMES[sound()], d -> {
                    save(() -> c().alertSound = SOUNDS[wrap(sound() + d, SOUNDS.length)]);
                    MassiveOsFreakyAddons.playAlert(1f, 1f);
                }))
                .with(new Hub.Button("Prøv en", () -> "Vis", () -> Toasts.show("Besked", "Sådan ser den ud."), true))
                .with(flag("Når en bot stopper", () -> c().botStopAlert, v -> c().botStopAlert = v)
                        .hint("Lyd og besked, når du er tabbet ud."))
                .with(new Hub.Button("Prøv den", () -> "Vis", () -> Desktop.notify("Auto Mine", "Sådan ser den ud."), true)
                        .when(() -> c().botStopAlert))
                .with(flag("Private beskeder", () -> c().privateMessages, v -> c().privateMessages = v)
                        .hint("En boble du kan klikke på for at svare."))
                .with(flag("Kompakt chat", () -> Boolean.TRUE.equals(c().compactChatEnabled), v -> c().compactChatEnabled = v)
                        .hint("Gentagne beskeder samles med et tal."))
                .with(new Hub.Button("Prøv en besked", () -> "Vis",
                        () -> PrivateMessages.received("Freaky", "Hej, sådan ser en besked ud."), true)));

        l.add(new Hub.Entry(GEAR, "Opdatering", () -> c().autoUpdateEnabled, CelleActions::toggleAutoUpdate)
                .status(() -> {
                    String s = AutoUpdater.getStatus();
                    return s == null ? "" : s;
                })
                .with(new Hub.Note(() -> "Du har " + MassiveOsFreakyAddons.VERSION
                        + (AutoUpdater.getLatestVersion() == null ? "" : ". Nyeste er " + AutoUpdater.getLatestVersion())
                        + "."))
                .with(flag("Test-versioner", () -> c().autoUpdatePreRelease, v -> c().autoUpdatePreRelease = v))
                .with(button("Ny version", "Tjek nu", CelleActions::checkForUpdateNow))
                .with(button("Hent den nyeste igen", "Hent", CelleActions::forceUpdateNow)
                        .hint("Hvis filen er gået i stykker.")));

        l.add(new Hub.Entry(GEAR, "Bots", null, null)
                .also("genstart server stop")
                .with(flag("Fortsæt efter genstart", () -> c().keepBots, v -> c().keepBots = v)
                        .hint("Fra: alle bots slukkes, når du forlader serveren.")));

        l.add(new Hub.Entry(GEAR, "Debug", () -> c().debugEnabled,
                () -> save(() -> c().debugEnabled = !c().debugEnabled))
                .also("log fejl")
                .with(flag("Skriv en log", () -> c().debugLogEnabled, v -> {
                    c().debugLogEnabled = v;
                    if (v) {
                        DebugLog.openSession();
                    }
                }))
                .with(flag("FPS-boks", () -> c().debugOverlayEnabled, v -> c().debugOverlayEnabled = v))
                .with(button("Kopier loggen", "Kopier", CelleActions::copyLog))
                .with(button("Læs indstillinger igen", "Læs", CelleActions::reloadConfig)
                        .hint("Hvis du har rettet i filen selv.")));
    }

    // ------------------------------------------------------------ the pieces

    /** A switch on a setting that is only a true or false in the config. */
    private static Hub.Row flag(String label, Supplier<Boolean> get, java.util.function.Consumer<Boolean> set) {
        return new Hub.Toggle(label, () -> on(get.get()), () -> save(() -> set.accept(!on(get.get()))));
    }

    private static Hub.Row minutes(Supplier<Integer> get, java.util.function.Consumer<Integer> set) {
        return new Hub.Choice("Stop efter", () -> get.get() == 0 ? "Aldrig" : get.get() < 60 || get.get() % 60 != 0
                ? get.get() + " min" : hours(get.get() / 60),
                d -> save(() -> set.accept(StopRules.step(StopRules.MINUTES, get.get(), d))));
    }

    private static Hub.Row amount(String label, Supplier<Integer> get, java.util.function.Consumer<Integer> set) {
        return new Hub.Choice(label, () -> get.get() == 0 ? "Aldrig" : String.valueOf(get.get()),
                d -> save(() -> set.accept(StopRules.step(StopRules.AMOUNTS, get.get(), d))));
    }

    private static String seconds(int ticks) {
        return one(ticks / 20.0) + " s";
    }

    private static Hub.Row button(String label, String text, Runnable press) {
        return new Hub.Button(label, () -> text, press, false);
    }

    /** A button for what cannot be taken back: the first click asks, the second does it. */
    private static Hub.Button sure(String key, String label, String text, Runnable press) {
        return sure(key, label, () -> text, press);
    }

    private static Hub.Button sure(String key, String label, Supplier<String> text, Runnable press) {
        return new Hub.Button(label, () -> asking(key) ? "Sikker?" : text.get(), () -> {
            if (asking(key)) {
                ASKED.remove(key);
                press.run();
            } else {
                ASKED.put(key, System.currentTimeMillis() + 4000);
            }
        }, false);
    }

    private static boolean asking(String key) {
        Long until = ASKED.get(key);
        return until != null && System.currentTimeMillis() < until;
    }

    /** Somewhere in the world to point at. */
    private static Hub.Button pick(String label, BooleanSupplier set, Runnable press, Runnable clear) {
        return new Hub.Button(label, () -> set.getAsBoolean() ? "Skift" : "Sæt", press, true)
                .clearable(set, () -> save(clear));
    }

    private static Hub.Row key(Supplier<KeyBinding> key) {
        return new Hub.Button("Tast", () -> {
            KeyBinding k = key.get();
            return k == null || k.getKeyCode() == 0 ? "Ingen"
                    : net.minecraft.client.settings.GameSettings.getKeyDisplayString(k.getKeyCode());
        }, () -> {
            Minecraft mc = Minecraft.getMinecraft();
            mc.displayGuiScreen(new GuiControls(mc.currentScreen, mc.gameSettings));
        }, false);
    }

    private static void show(GuiScreen screen) {
        Minecraft.getMinecraft().displayGuiScreen(screen);
    }

    private static void save(Runnable change) {
        change.run();
        c().save();
    }

    private static boolean on(Boolean b) {
        return Boolean.TRUE.equals(b);
    }

    private static int wrap(int v, int n) {
        return ((v % n) + n) % n;
    }

    private static int between(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double step(double v, double by, double lo, double hi) {
        return Math.max(lo, Math.min(hi, Math.round((v + by) * 10.0) / 10.0));
    }

    private static String one(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', Lang.english() ? '.' : ',');
    }

    private static boolean names() {
        return on(c().playerEspEnabled);
    }

    private static String hours(int n) {
        return n + (n == 1 ? " time" : " timer");
    }

    private static int five() {
        return GuiScreen.isShiftKeyDown() ? 5 : 1;
    }

    /** Until when a second click on "Glem" means it. */
    /** Buttons that have asked "Sikker?", and until when a second click counts. */
    private static final java.util.Map<String, Long> ASKED = new java.util.HashMap<String, Long>();

    private static String mine(String id) {
        Celle c = CelleScanner.lookup(id, System.currentTimeMillis());
        return c == null ? unseen(id) : MyCelleWatch.left(c.soonest() - System.currentTimeMillis());
    }

    private static String unseen(String id) {
        CellePositions.Entry e = CellePositions.get(id);
        return e == null || !e.placed() ? "ikke set endnu" : "";
    }

    private static List<String> picks() {
        return c().celleBuyerWhitelist == null ? Collections.<String>emptyList() : c().celleBuyerWhitelist;
    }

    private static boolean others() {
        return c().espMobs || c().espAnimals || c().espItems;
    }

    private static final int[] GLOWS = {-1, 0xFFFFFF, 0xFF4D5E, 0xFF9A3D, 0xFFD84D, 0x4DFF88, 0x4DD8FF, 0x4D7CFF,
            0xA86BFF, 0xFF6BC8};
    private static final String[] GLOW_NAMES = {"Spillerens", "Hvid", "Rød", "Orange", "Gul", "Grøn", "Cyan", "Blå",
            "Lilla", "Pink"};

    private static int accent() {
        return Style.presetIndex(ThemeKey.ACCENT.get());
    }

    private static int glow() {
        for (int i = 0; i < GLOWS.length; i++) {
            if (GLOWS[i] == ThemeKey.ESP_GLOW.get()) {
                return i;
            }
        }
        return -1;
    }

    private static Hub.Row glowColour() {
        Hub.Choice row = new Hub.Choice("Glow farve", () -> glow() < 0 ? "Egen" : GLOW_NAMES[glow()],
                d -> ThemeStore.set(ThemeKey.ESP_GLOW, GLOWS[glow() < 0 ? 0 : wrap(glow() + d, GLOWS.length)]));
        row.swatch = ThemeKey.ESP_GLOW::get;
        return row.hint("Spillerens: blå venner, grøn vagt, rød andre.");
    }

    private static int espMode() {
        return Math.max(0, Arrays.asList(ESP_MODES).indexOf(c().espMode));
    }

    private static int sound() {
        return Math.max(0, Arrays.asList(SOUNDS).indexOf(c().alertSound));
    }

    private static int outline() {
        return c().autoMineOutline == null ? 0 : between(c().autoMineOutline, 0, OUTLINES.length - 1);
    }

    private static int percent() {
        return c().autoMinePickaxeMinPercent == null ? 0 : c().autoMinePickaxeMinPercent;
    }

    private static int iron() {
        return !on(c().autoMineCollectDrops) ? 2 : (on(c().autoMineCollectLoose) ? 1 : 0);
    }

    private static int staff() {
        return on(c().autoMineStaffDisconnect) ? 1 : (on(c().autoMineStaffAlert) ? 0 : 2);
    }

    private static MineProfile mine() {
        return c().activeMineProfile();
    }

    private static Hub.Row whichTheme() {
        Hub.Choice row = new Hub.Choice("Tema", () -> ThemeStore.nameOf(ThemeStore.current()), d -> {
            List<String> all = ThemeStore.ids();
            ThemeStore.use(all.get(wrap(all.indexOf(ThemeStore.current()) + d, all.size())));
        });
        row.own = true;
        return row;
    }

    private static Hub.Row whichMine() {
        Hub.Choice row = new Hub.Choice("Mine", () -> mine().displayName(), HubList::switchMine);
        row.own = true;
        return row;
    }

    private static void useMine(int index) {
        c().mineProfileIndex = index;
        c().save();
        AutoMine.invalidatePlan(); // it was made for the box of the mine before
    }

    private static void switchMine(int by) {
        useMine(wrap(c().mineProfileIndex + by, c().mineProfiles.size()));
    }

    private static void newMine() {
        c().mineProfiles.add(new MineProfile("Mine " + (c().mineProfiles.size() + 1)));
        useMine(c().mineProfiles.size() - 1);
        MineGuide.start();
    }

    private static void renameMine(String name) {
        if (!name.trim().isEmpty()) {
            mine().name = name.trim();
            c().save();
        }
    }

    private static void deleteMine() {
        if (c().mineProfiles.size() > 1) {
            int at = c().mineProfiles.indexOf(mine());
            c().mineProfiles.remove(at);
            useMine(Math.min(at, c().mineProfiles.size() - 1));
        }
    }

    private static void clearArea() {
        mine().areaSet = false;
        c().mineAreaSet = false;
        c().save();
        AutoMine.invalidatePlan();
    }

    private static String mineStatus() {
        if (AutoMine.noPickaxeTypeAllowed()) {
            return "Ingen slags hakke er slået til.";
        }
        if (!c().autoMineEnabled) {
            return "";
        }
        int left = AutoMine.pickaxeLeft(), hour = AutoMine.ironPerHour();
        return Lang.t(AutoMine.statusLine()) + ". " + Lang.t(AutoMine.blocksBroken() + " blokke, "
                + AutoMine.ironInBag() + " jern") + (hour < 0 ? "" : Lang.t(" (" + hour + " i timen)"))
                + (left < 0 ? "" : Lang.t(", hakke " + left + "%"));
    }

    private static void playerInfo(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (name.trim().isEmpty() || mc.theWorld == null) {
            return;
        }
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p.getName().equalsIgnoreCase(name.trim())) {
                PlayerInfo.open(new GuiPlayerInfo(p));
                return;
            }
        }
        PlayerInfo.open(new GuiPlayerInfo(name.trim()));
    }
}
