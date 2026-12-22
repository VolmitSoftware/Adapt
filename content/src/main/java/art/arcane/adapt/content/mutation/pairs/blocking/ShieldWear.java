package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingTemper;
import art.arcane.adapt.content.adaptation.blocking.BlockingTemperedGuard;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shield wear for the abilities that pay for or mend it. Tempered Guard's own roll reads 0 for a player who mutated
 * Blocking, so they roll their own at its middle-level odds and amount.
 */
final class ShieldWear {
  /** Tempered Guard's repair chance at its middle level. */
  static final double TEMPER_CHANCE = 0.35D;
  /** Tempered Guard's repair amount at its middle level. */
  static final int TEMPER_REPAIR = 5;
  private static final int PATCH_TICKS = 100;

  private ShieldWear() {
  }

  /** Whether the event wears a shield. */
  static boolean shieldWear(PlayerItemDamageEvent e) {
    return e.damage() > 0 && BlockingTemperedGuard.isShieldDamage(e.item());
  }

  /** Takes one of the first of {@code types} the player carries; the type taken, or null when none. */
  static @Nullable Id spend(PlayerRef p, List<Id> types) {
    return spend(p, types, true);
  }

  /**
   * As {@link #spend(PlayerRef, List)} for an ability whose own patch cue shows the item going into the shield, so no
   * fly-in is drawn.
   */
  static @Nullable Id spendPatch(PlayerRef p, List<Id> types) {
    return spend(p, types, false);
  }

  private static @Nullable Id spend(PlayerRef p, List<Id> types, boolean flyIn) {
    PlayerInventoryRef inventory = p.inventory();
    for (Id type : types) {
      if (inventory.contains(type, 1) && inventory.removeItem(type, 1) == 1) {
        ItemRef spent = AdaptApi.platform().host().items().create(type, 1);
        if (flyIn) {
          GuardFx.flyIn(spent, p.location().add(0D, 0.8D, 0D), p);
        }
        GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_PATCH).item(spent).forTicks(PATCH_TICKS));
        return type;
      }
    }
    return null;
  }

  /**
   * The patch cue on {@code p}'s shield for spent {@code type}, {@code set} when the patch mended the shield. Clients
   * without cues see {@code cracks} cracks of the type at the shield point and hear {@code sound}; pack clients a
   * fragment there.
   */
  static void patchCue(PairAbility<?> owner, PlayerRef p, Id cue, Id type, boolean set, Id sound, float volume, float pitch,
                       int cracks) {
    Vec3 shield = GuardFx.shieldOffset(p);
    GuardFx.cue(owner, (EntityRef) p, cue, FxArgs.builder().vector("direction", GuardFx.level(p)).id("block", type)
            .flag("set", set).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback.particle(GuardFx.crack(type), cracks, shield.x(), shield.y(), shield.z(), 0.12D, 0.03D)
            .sound(sound, volume, pitch));
    GuardFx.packCard(owner, p.location().add(shield), p, PackLook.FRAGMENT, null, 0.2D, GuardFx.facing(GuardFx.level(p)), 5,
        GuardFx.others(p));
  }

  /** Restores up to {@code amount} durability on the held shield; what was restored. */
  static int mend(PairAbility<?> owner, PlayerRef p, int amount) {
    return mend(owner, p, amount, BlockingDeclarations.CUE_TEMPER);
  }

  /** As {@link #mend(PairAbility, PlayerRef, int)}, the repair flash drawn as {@code cue}. */
  static int mend(PairAbility<?> owner, PlayerRef p, int amount, Id cue) {
    int restored = BlockingTemper.repairShield(owner, p.inventory(), amount);
    if (restored > 0) {
      BlockingTemperedGuard.temperGlint(owner, p, cue);
    }
    return restored;
  }
}
