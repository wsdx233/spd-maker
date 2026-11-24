package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.watabou.utils.Bundle;
import org.junit.Test;

import static org.junit.Assert.*;

public class EquipmentPersistenceTest {
    private static final class ArtifactProbe extends RegisteredArtifact {
        int charge() { return charge; }
        int cooldown() { return cooldown; }
    }

    @Test public void generatedArtifactIdsPersistAndRemainIndependent() {
        ModDataComponent data = new ModDataComponent();
        data.markArtifactGenerated("equipment_test:first");
        data.markArtifactGenerated("other_mod:first");
        Bundle saved = new Bundle();
        data.store(saved);
        ModDataComponent restored = new ModDataComponent();
        restored.restore(saved);
        assertTrue(restored.artifactGenerated("equipment_test:first"));
        assertTrue(restored.artifactGenerated("other_mod:first"));
        assertFalse(restored.artifactGenerated("equipment_test:second"));
        assertFalse(new ModDataComponent().artifactGenerated("equipment_test:first"));
    }

    @Test public void missingArtifactAndTrinketKeepUpgradesForReinstall() {
        QuickSlot previous = Dungeon.quickslot;
        Dungeon.quickslot = new QuickSlot();
        try {
            RegisteredArtifact artifact = new RegisteredArtifact("uninstalled:artifact");
            artifact.level(4);
            Bundle saved = new Bundle();
            artifact.storeInBundle(saved);
            saved.put("charge", 7);
            saved.put("spd_bridge.artifact_cooldown", 2);
            ArtifactProbe restored = new ArtifactProbe();
            restored.restoreFromBundle(saved);
            assertEquals("uninstalled:artifact", restored.contentId());
            assertEquals(4, restored.level());
            assertEquals(7, restored.charge());
            assertEquals(2, restored.cooldown());

            RegisteredTrinket trinket = new RegisteredTrinket("uninstalled:trinket");
            trinket.level(5);
            Bundle trinketSave = new Bundle();
            trinket.storeInBundle(trinketSave);
            RegisteredTrinket trinketRestored = new RegisteredTrinket();
            trinketRestored.restoreFromBundle(trinketSave);
            assertEquals("uninstalled:trinket", trinketRestored.contentId());
            assertEquals(5, trinketRestored.level());
            assertFalse(trinketRestored.canUpgrade());
        } finally {
            Dungeon.quickslot = previous;
        }
    }
}
