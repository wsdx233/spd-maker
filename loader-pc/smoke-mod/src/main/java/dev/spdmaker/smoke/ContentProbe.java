package dev.spdmaker.smoke;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.GameWorld;
import dev.spdmaker.bridge.ModDataComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Uses a real slot and native GameScene rather than a separately instantiated Bundle fixture. */
@Mixin(value = GameScene.class, remap = false)
abstract class ContentProbe {
    @Unique private int spdSmoke$contentStep;
    @Unique private int spdSmoke$wandCharge;
    @Unique private long spdSmoke$contentDeadline;
    @Unique private static final String SPD_SMOKE_PREFIX = "m2_validation:";

    @Inject(method = "update()V", at = @At("TAIL"))
    private void spdSmoke$content(CallbackInfo ci) throws IOException {
        String phase = System.getProperty("spd.smoke.content", "");
        if (phase.isEmpty() || spdSmoke$contentStep == -1 || Dungeon.hero == null) return;
        if (spdSmoke$contentDeadline == 0) spdSmoke$contentDeadline = System.nanoTime() + 15_000_000_000L;
        spdSmoke$require(System.nanoTime() < spdSmoke$contentDeadline && Dungeon.hero.isAlive(),
                "Content probe stalled: " + phase + " step " + spdSmoke$contentStep);
        if (!Dungeon.hero.ready) return;
        Hero hero = Dungeon.hero;
        Potion tonic = spdSmoke$find(hero, "tonic", Potion.class);
        Scroll inscription = spdSmoke$find(hero, "inscription", Scroll.class);
        Artifact compass = spdSmoke$find(hero, "compass", Artifact.class);
        Wand lumen = spdSmoke$find(hero, "lumen", Wand.class);
        Ring band = spdSmoke$find(hero, "band", Ring.class);
        Armor mantle = spdSmoke$find(hero, "mantle", Armor.class);

        if (phase.equals("start")) {
            if (spdSmoke$contentStep == 0) {
                spdSmoke$require(!tonic.isKnown() && !inscription.isKnown(), "Fresh consumables were identified");
                hero.HP = Math.max(1, hero.HT - 6);
                int hp = hero.HP;
                tonic.execute(hero, Potion.AC_DRINK);
                spdSmoke$require(tonic.quantity() == 2 && hero.HP == hp + 4 && tonic.isKnown(), "Native potion use failed");
                spdSmoke$require(((Potion) ContentBundles.newItem(SPD_SMOKE_PREFIX + "tonic")).isKnown(),
                        "Potion identification did not propagate to other instances");
                spdSmoke$alchemy(tonic);
                spdSmoke$contentStep = 1;
            } else if (spdSmoke$contentStep == 1) {
                inscription.execute(hero, Scroll.AC_READ);
                spdSmoke$require(inscription.quantity() == 1 && inscription.isKnown(), "Native scroll use failed");
                spdSmoke$require(ModDataComponent.dungeon().getInt(SPD_SMOKE_PREFIX + "drunk", 0) == 1
                        && ModDataComponent.dungeon().getInt(SPD_SMOKE_PREFIX + "read", 0) == 1,
                        "Lua potion or scroll callback did not run");
                spdSmoke$contentStep = 2;
            } else if (spdSmoke$contentStep == 2) {
                spdSmoke$require(compass.doEquip(hero), "Artifact could not be equipped");
                spdSmoke$contentStep = 3;
            } else if (spdSmoke$contentStep == 3) {
                spdSmoke$require(GameWorld.item(compass).setCharge(4), "Charge handle refused artifact");
                compass.execute(hero, "ACTIVATE");
                spdSmoke$require(((ContentBundles.Content) compass).state().getInt("uses", 0) == 1
                        && GameWorld.item(compass).charge() == 3, "Artifact callback or resource cost failed");
                spdSmoke$contentStep = 4;
            } else if (spdSmoke$contentStep == 4) {
                int strength = hero.STR();
                spdSmoke$require(band.doEquip(hero) && hero.STR() > strength, "Ring stats did not affect the equipped hero");
                spdSmoke$contentStep = 5;
            } else if (spdSmoke$contentStep == 5) {
                spdSmoke$require(mantle.doEquip(hero) && hero.belongings.armor == mantle, "Armor equip failed");
                spdSmoke$contentStep = 6;
            } else if (spdSmoke$contentStep == 6) {
                // Hero.ready is set on the actor thread just before it resets the scene selector.
                // Send input on a subsequent frame, like a real player action.
                spdSmoke$contentStep = 7;
            } else if (spdSmoke$contentStep == 7) {
                spdSmoke$wandCharge = lumen.curCharges;
                int destination = GameWorld.world().neighbors(hero.pos).stream()
                        .filter(cell -> Dungeon.level.insideMap(cell) && Dungeon.level.passable[cell]
                                && new Ballistica(hero.pos, cell, lumen.collisionProperties(cell)).collisionPos != hero.pos)
                        .findFirst().orElseThrow();
                spdSmoke$require(!GameScene.interfaceBlockingHero(), "A window blocked wand targeting");
                spdSmoke$require(spdSmoke$wandCharge > 0 && !lumen.cursed, "Fixture wand is not ready to cast");
                lumen.execute(hero, Wand.AC_ZAP);
                GameScene.handleCell(destination);
                spdSmoke$require(!hero.ready, "Native targeting did not start the wand cast");
                spdSmoke$contentStep = 8;
            } else if (ModDataComponent.dungeon().getInt(SPD_SMOKE_PREFIX + "zaps", 0) == 1) {
                spdSmoke$require(lumen.curCharges == spdSmoke$wandCharge - 1, "Wand did not spend a charge");
                spdSmoke$finish(phase);
            }
        } else {
            spdSmoke$require(tonic.quantity() == 2 && inscription.quantity() == 1, "Consumable quantities changed on continue");
            spdSmoke$require(((ContentBundles.Content) compass).state().getInt("uses", 0) == 1,
                    "Artifact state did not survive continue");
            spdSmoke$require(hero.belongings.armor == mantle && hero.belongings.artifact == compass,
                    "Equipped items lost their native type or slot");
            if (phase.equals("missing")) {
                spdSmoke$require(ContentBundles.newItem(SPD_SMOKE_PREFIX + "tonic") == null, "Mod was not removed");
                compass.execute(hero, "ACTIVATE");
                spdSmoke$require(((ContentBundles.Content) compass).state().getInt("uses", 0) == 1,
                        "Missing item executed its callback");
                mantle.level(2); // A native field changed on the missing-mod save must still win after reinstall.
            } else if (phase.equals("restored")) {
                spdSmoke$require(ModRuntime.isRegisteredItem(SPD_SMOKE_PREFIX + "tonic") && tonic.isKnown()
                        && inscription.isKnown() && mantle.level() == 2, "Reinstall did not restore the bound content and run identification");
                spdSmoke$require(ModDataComponent.dungeon().getInt(SPD_SMOKE_PREFIX + "zaps", 0) == 1,
                        "Run state lost across missing-mod save");
                spdSmoke$require(GameWorld.item(compass).setCharge(4), "Reinstalled artifact refused a charge");
                compass.execute(hero, "ACTIVATE");
                spdSmoke$require(((ContentBundles.Content) compass).state().getInt("uses", 0) == 2
                        && GameWorld.item(compass).charge() == 3, "Reinstalled artifact did not resume its callback");
            } else throw new AssertionError("Unknown content smoke phase: " + phase);
            spdSmoke$finish(phase);
        }
    }

    @Unique private void spdSmoke$alchemy(Potion tonic) {
        Potion input = (Potion) tonic.duplicate();
        input.quantity(1);
        Food ration = (Food) new Food().identify();
        ArrayList<Item> ingredients = new ArrayList<>(List.of(input, ration));
        Recipe recipe = Recipe.findRecipes(ingredients).stream().filter(candidate -> {
            Item sample = candidate.sampleOutput(ingredients);
            return sample != null && (SPD_SMOKE_PREFIX + "inscription").equals(ContentBundles.id(sample));
        }).findFirst().orElseThrow();
        spdSmoke$require(recipe.cost(ingredients) == 2, "Alchemy energy cost was not applied");
        Item result = recipe.brew(ingredients);
        spdSmoke$require((SPD_SMOKE_PREFIX + "inscription").equals(ContentBundles.id(result)) && result.quantity() == 2
                && input.quantity() == 0 && ration.quantity() == 0, "Alchemy output or consumption failed");
        Random.pushGenerator(54329L);
        boolean found = false;
        try {
            for (int i = 0; i < 8; i++) {
                if ((SPD_SMOKE_PREFIX + "tonic").equals(ContentBundles.id(Generator.randomUsingDefaults(Generator.Category.POTION)))) {
                    found = true;
                    break;
                }
            }
        } finally { Random.popGenerator(); }
        spdSmoke$require(found, "Potion did not enter the native generator pool");
    }

    @Unique private static <T extends Item> T spdSmoke$find(Hero hero, String name, Class<T> type) {
        for (Item item : hero.belongings) {
            if ((SPD_SMOKE_PREFIX + name).equals(ContentBundles.id(item))) return type.cast(item);
        }
        throw new AssertionError("Content item missing: " + name);
    }

    @Unique private void spdSmoke$finish(String phase) throws IOException {
        Dungeon.saveAll();
        spdSmoke$contentStep = -1;
        System.out.println("SPD content round-trip passed: " + phase);
        Gdx.app.exit();
    }

    @Unique private static void spdSmoke$require(boolean passed, String problem) {
        if (!passed) throw new AssertionError(problem);
    }
}
