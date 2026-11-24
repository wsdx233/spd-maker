package dev.spdmaker.example.showcase;

import dev.spdmaker.api.ChallengeSpec;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.NpcSpec;
import dev.spdmaker.api.SpdMod;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.LevelEditor;
import dev.spdmaker.api.world.ShopEntry;
import dev.spdmaker.api.world.Targeting;
import dev.spdmaker.api.world.World;

public final class ContentShowcase implements SpdMod {
    private static final String ICON = "textures/ward.png";
    private static final String SEED = "vanilla:sungrass_seed";
    private static final String QUEST = "return_the_lens";
    private static final String CHALLENGE = "thin_draughts";
    private static final String KEEPER = "Keeper Tansy";

    @Override public void register(ModContext mod) {
        mod.messages("en", "en.properties");
        mod.challenge(CHALLENGE, ChallengeSpec.builder("Thin Draughts")
                .description("Dew Tonic restores 3 HP instead of 8. Other healing is unchanged.")
                .icon("textures/tonic.png").build());
        registerItems(mod);
        registerHero(mod);
        registerWorkshop(mod);
    }

    private static void registerItems(ModContext mod) {
        mod.potion("dew_tonic", p -> p.texture("textures/tonic.png").identifiedByDefault(true)
                .price(6).alchemyEnergy(1).onDrink((ctx, hero, item) -> {
                    World world = ctx.world();
                    boolean thin = world.isChallengeActive(ctx.id(CHALLENGE));
                    hero.heal(thin ? 3 : 8);
                    world.log(thin ? "Thin Draughts weakens the dew tonic." : "The dew tonic soothes your wounds.");
                }));
        mod.scroll("ward_scroll", s -> s.texture("textures/scroll.png").identifiedByDefault(true)
                .price(10).alchemyEnergy(1).onRead((ctx, hero, item) -> {
                    hero.addShield(6);
                    ctx.world().log("A paper ward unfolds around you.");
                }));
        mod.artifact("ward_lantern", a -> a.texture("textures/lantern.png")
                .chargeCap(3, 0).chargeRate(0.25f, 0).activeAction("KINDLE", 1, 1)
                .onActivate((ctx, hero, item, target) -> {
                    hero.addShield(4);
                    ctx.world().log("The ward lantern flares.");
                }));
        mod.item("brass_lens", i -> i.texture("textures/lens.png").unique(true).price(0).alchemyEnergy(0));
        mod.recipe("etch_ward", r -> r.input(mod.id("dew_tonic"), 1).input(SEED, 1)
                .energyCost(2).output(mod.id("ward_scroll"), 1));
    }

    private static void registerHero(ModContext mod) {
        mod.talent("pocket_ward", t -> t.icon(ICON).activeSkill(new HeroEffects.Skill(ICON, 6, Targeting.SELF,
                (ctx, hero, target, points) -> hero.addShield(2 * points))));
        mod.talent("paper_armour", t -> t.tier(2).icon(ICON)
                .onScrollUsed((ctx, hero, points, item) -> hero.addShield(points)));
        mod.talent("second_wind", t -> t.tier(3).maxPoints(3).icon(ICON)
                .onKill((ctx, hero, victim, points) -> hero.heal(points)));
        mod.talent("bright_flame", t -> t.tier(4).maxPoints(3).icon(ICON)
                .onArtifactUsed((ctx, hero, points, item) -> hero.addShield(points)));
        mod.subclass("lamplighter", s -> s.icon(ICON)
                .tier3Talents(java.util.List.of(mod.id("second_wind"))));
        mod.armorAbility("beacon", a -> a.icon(ICON).targeting(Targeting.SELF)
                .tier4Talents(java.util.List.of(mod.id("bright_flame")))
                .onActivate((ctx, hero, cell) -> hero.addShield(10)));
        mod.hero("glasswright", h -> h.base(HeroSpec.Base.WARRIOR).color(0x72dbc5).avatar(ICON)
                .tier1(java.util.List.of(mod.id("pocket_ward")))
                .tier2(java.util.List.of(mod.id("paper_armour")))
                .tier3(java.util.List.of())
                .subclasses(java.util.List.of(mod.id("lamplighter")))
                .armorAbilities(java.util.List.of(mod.id("beacon")))
                .kit(new HeroSpec.Kit(null, null, null,
                        java.util.List.of(new HeroSpec.Entry(mod.id("dew_tonic"), ItemOptions.DEFAULT),
                                new HeroSpec.Entry(mod.id("ward_scroll"), ItemOptions.DEFAULT)), java.util.List.of())));
    }

    private static void registerWorkshop(ModContext mod) {
        mod.npc("tansy", NpcSpec.builder().questId(mod.id(QUEST))
                .onInteract((ctx, hero, npc) -> talkToKeeper(ctx, hero)).build());
        mod.floor("glassworks", f -> f.branchId(mod.id("glassworks_route")).depths(1).entry(1, 0, "portal")
                .baseTheme(FloorSpec.Theme.PRISON).builder(FloorSpec.Layout.CUSTOM).mobLimit(0)
                .onBuildMap((ctx, map) -> buildWorkshop(map)).onPopulate(ContentShowcase::stockWorkshop)
                .onEnter((ctx, hero) -> ctx.world().log("You enter the Glassworks. Keeper Tansy is by the stairs.")));
    }

    private static boolean buildWorkshop(LevelEditor map) {
        map.resize(19, 11);
        map.fill("wall");
        map.rect(1, 1, 17, 9, "empty");
        map.line(3, 5, 17, 5, "empty_deco");
        map.rect(9, 1, 1, 3, "wall");
        map.rect(9, 7, 1, 3, "wall");
        map.setTerrain(map.cell(5, 7), "alchemy");
        map.setEntrance(map.cell(2, 5));
        return true;
    }

    private static void stockWorkshop(ActionContext ctx, LevelEditor map) {
        map.placeNpc(ctx.id("tansy"), map.cell(4, 4));
        map.dropItem(ctx.id("ward_lantern"), map.cell(5, 3), new ItemOptions(1, 0, true, false, -1));
        ItemOptions pair = new ItemOptions(2, 0, null, null, -1);
        map.dropItem(ctx.id("dew_tonic"), map.cell(4, 7), pair);
        map.dropItem(SEED, map.cell(6, 7), pair);
        map.placeChest(map.cell(16, 5), ctx.id("brass_lens"), false);
        map.spawnMob("vanilla:rat", map.cell(14, 4));
    }

    private static void talkToKeeper(ActionContext ctx, HeroHandle hero) {
        World world = ctx.world();
        ModData quest = world.dungeonData();
        String stage = quest.get(QUEST, "new");
        if ("complete".equals(stage)) {
            world.openShop(java.util.List.of(new ShopEntry(ctx.id("dew_tonic"), 6),
                    new ShopEntry(ctx.id("ward_scroll"), 10), new ShopEntry(SEED, 4)));
            return;
        }
        ItemHandle lens = hero.findItem(ctx.id("brass_lens"));
        if (lens != null && hero.removeItem(lens, 1)) {
            quest.put(QUEST, "complete");
            hero.addGold(25);
            hero.addEnergy(2);
            world.showMessage(KEEPER, "My brass lens! Take 25 gold and 2 energy. Try a Dew Tonic and a "
                    + "Sungrass seed in my alchemy pot. Talk to me again to trade.");
        } else if ("new".equals(stage)) {
            quest.put(QUEST, "searching");
            world.showMessage(KEEPER, "A rat made off with my Brass Lens. Check the chest in the east room "
                    + "and bring it back. The Ward Lantern on the west shelf is yours to borrow.");
        } else {
            world.showMessage(KEEPER, "The Brass Lens is in the chest east of here. Bring it back when you find it.");
        }
    }
}
