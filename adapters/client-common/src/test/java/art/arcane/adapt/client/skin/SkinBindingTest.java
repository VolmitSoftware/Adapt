package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SkinBindingTest {
    private long now = 1_000L;
    private final SkinBinding binding = new SkinBinding(() -> now);

    private static SkinView skin(int skinId, int rows, String kit) {
        return new SkinView(skinId, rows, MenuSkin.builder("golemancy:golem", kit).build(), List.of());
    }

    private static final class RecordingTarget implements SkinBinding.Target {
        private final int skinId;
        private final List<SkinView> applied = new ArrayList<>();

        private RecordingTarget(int skinId) {
            this.skinId = skinId;
        }

        @Override
        public int skinId() {
            return skinId;
        }

        @Override
        public void apply(SkinView skin) {
            applied.add(skin);
        }
    }

    @Test
    void nextChestWithTheSameRowsTakesTheSkinOnce() {
        SkinView skin = skin(7, 3, "golemancy");
        binding.open(skin);
        assertSame(skin, binding.claim(SkinPlan.Window.chest(3)));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
    }

    @Test
    void anotherContainerOrRowCountDropsTheSkin() {
        binding.open(skin(7, 3, "golemancy"));
        assertNull(binding.claim(null));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));

        binding.open(skin(8, 3, "golemancy"));
        assertNull(binding.claim(SkinPlan.Window.chest(6)));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
    }

    @Test
    void aDispenserTakesAThreeRowSkinLaidOnItsGridButNotAChestSkin() {
        SkinView dispenser = new SkinView(9, 3, MenuSkin.dispenserStorage("crafting:backpack", "crafting"), List.of());
        binding.open(dispenser);
        assertSame(dispenser, binding.claim(SkinPlan.Window.DISPENSER));

        binding.open(new SkinView(10, 3, MenuSkin.storage("crafting:backpack", "crafting", 3), List.of()));
        assertNull(binding.claim(SkinPlan.Window.DISPENSER));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
    }

    @Test
    void skinNoContainerTookInTimeIsDropped() {
        binding.open(skin(7, 3, "golemancy"));
        now += SkinBinding.PENDING_MILLIS + 1;
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
    }

    @Test
    void laterSkinReplacesTheWaitingOne() {
        binding.open(skin(7, 3, "golemancy"));
        SkinView later = skin(8, 2, "golemancy");
        binding.open(later);
        assertSame(later, binding.claim(SkinPlan.Window.chest(2)));
    }

    @Test
    void updateReachesOnlyTheOpenChestOfTheSameSkin() {
        RecordingTarget target = new RecordingTarget(7);
        binding.shown(target);
        binding.update(skin(9, 3, "golemancy"));
        SkinView update = skin(7, 3, "tome");
        binding.update(update);
        assertEquals(List.of(update), target.applied);

        binding.hidden(target);
        binding.update(skin(7, 3, "golemancy"));
        assertEquals(1, target.applied.size());
    }

    @Test
    void hidingAReplacedScreenKeepsTheNewOne() {
        RecordingTarget first = new RecordingTarget(7);
        RecordingTarget second = new RecordingTarget(8);
        binding.shown(first);
        binding.shown(second);
        binding.hidden(first);
        binding.update(skin(8, 3, "golemancy"));
        assertEquals(1, second.applied.size());
    }

    @Test
    void updateBeforeTheChestOpensRefreshesTheWaitingSkin() {
        binding.open(skin(7, 3, "golemancy"));
        SkinView update = skin(7, 3, "tome");
        binding.update(update);
        binding.update(skin(9, 3, "golemancy"));
        assertSame(update, binding.claim(SkinPlan.Window.chest(3)));
    }

    @Test
    void resetForgetsTheWaitingSkinAndTheOpenChest() {
        RecordingTarget target = new RecordingTarget(7);
        binding.shown(target);
        binding.open(skin(8, 3, "golemancy"));
        binding.reset();
        binding.update(skin(7, 3, "golemancy"));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
        assertEquals(0, target.applied.size());
    }
}
