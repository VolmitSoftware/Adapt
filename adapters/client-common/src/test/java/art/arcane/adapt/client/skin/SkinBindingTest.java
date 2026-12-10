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
    private final Object world = new Object();

    private static SkinView skin(int skinId, int rows, String kit) {
        return new SkinView(skinId, rows, MenuSkin.builder("golemancy:golem", kit).build(), List.of());
    }

    private static final class RecordingTarget implements SkinBinding.Target {
        private final int skinId;
        private final List<SkinView> applied = new ArrayList<>();
        private SkinView view;

        private RecordingTarget(int skinId) {
            this.skinId = skinId;
        }

        private RecordingTarget(SkinView view) {
            this(view.skinId());
            this.view = view;
        }

        @Override
        public int skinId() {
            return skinId;
        }

        @Override
        public SkinView view() {
            return view;
        }

        @Override
        public void apply(SkinView skin) {
            view = skin;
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
    void aSecondOpenForTheVisibleMenuKeepsItsLatestSkin() {
        SkinPlan.Window window = SkinPlan.Window.chest(3);
        binding.open(skin(7, 3, "rift"));
        RecordingTarget first = new RecordingTarget(binding.claim(window));
        binding.shown(first, world);
        SkinView updated = skin(7, 3, "tome");
        binding.update(updated);

        assertSame(updated, binding.claim(window, first, world));
        assertNull(binding.claim(window));
    }

    @Test
    void aClosedHiddenOrResetScreenCannotGiveItsSkinToAnotherOpen() {
        SkinPlan.Window window = SkinPlan.Window.chest(3);
        RecordingTarget old = new RecordingTarget(skin(7, 3, "rift"));
        RecordingTarget other = new RecordingTarget(skin(8, 3, "tome"));
        binding.shown(old, world);
        assertNull(binding.claim(window, null, world));
        assertNull(binding.claim(window, other, world));
        assertNull(binding.claim(window, old, new Object()));

        binding.hidden(old);
        assertNull(binding.claim(window, old, world));

        binding.shown(old, world);
        binding.reset();
        assertNull(binding.claim(window, old, world));
    }

    @Test
    void aFreshSkinAnnouncementSupersedesEvenAnExactRetitle() {
        SkinPlan.Window window = SkinPlan.Window.chest(3);
        RecordingTarget old = new RecordingTarget(skin(7, 3, "rift"));
        SkinView next = skin(8, 3, "tome");
        binding.shown(old, world);
        binding.open(next);
        assertSame(next, binding.claim(window, old, world));

        binding.open(skin(9, 2, "golemancy"));
        assertNull(binding.claim(window, old, world));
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
        binding.shown(target, world);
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
        binding.shown(first, world);
        binding.shown(second, world);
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
        binding.shown(target, world);
        binding.open(skin(8, 3, "golemancy"));
        binding.reset();
        binding.update(skin(7, 3, "golemancy"));
        assertNull(binding.claim(SkinPlan.Window.chest(3)));
        assertEquals(0, target.applied.size());
    }
}
