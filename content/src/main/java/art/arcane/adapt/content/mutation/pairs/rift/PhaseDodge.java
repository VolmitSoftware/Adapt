package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** Rift leading Unarmed, second ability: with empty hands a melee hit can miss as you phase a step aside. */
public final class PhaseDodge extends PairAbility<PhaseDodge.Config> {
  public PhaseDodge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.entity() instanceof PlayerRef player)
        || !empty(player.inventory().mainHand()) || !empty(player.inventory().offHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc origin = player.location();
    Loc aside = aside(player, origin, e.damager());
    if (aside == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    fx(origin.add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.REVERSE_PORTAL, 10, 0.4D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.8F);
    player.teleport(aside, TeleportCause.PLUGIN);
    return Outcome.INSTANT;
  }

  /** A safe spot one step to either side of the line from the attacker, the closer side tried first at random. */
  private @Nullable Loc aside(PlayerRef player, Loc origin, @Nullable EntityRef attacker) {
    Vec3 from = attacker == null || !attacker.location().sameWorld(origin)
        ? player.eyeLocation().direction().multiply(-1D)
        : origin.position().subtract(attacker.location().position());
    Vec3 level = from.withY(0D);
    if (level.lengthSquared() < 0.0001D) {
      level = new Vec3(1D, 0D, 0D);
    }
    Vec3 side = new Vec3(-level.z(), 0D, level.x()).normalize().multiply(Math.max(0.5D, getConfig().stepBlocks));
    boolean left = ThreadLocalRandom.current().nextBoolean();
    for (int i = 0; i < 2; i++) {
      Vec3 offset = (left == (i == 0)) ? side : side.multiply(-1D);
      Loc spot = origin.add(offset);
      if (RiftBlinkPath.isSafeDestination(spot, player.height())
          && RiftBlinkPath.hasClearSight(player.eyeLocation(), spot.add(0D, player.eyeLocation().y() - origin.y(), 0D))
          && canInteract(player, spot) && checkRegion(player, spot)) {
        return spot;
      }
    }
    return null;
  }

  private static boolean empty(@Nullable ItemRef item) {
    return item == null || item.isEmpty() || item.type().isAir();
  }

  @ConfigDescription("With empty hands, a melee hit can pass through you as you phase a step aside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a melee hit passes through you at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values dodge more hits.")
    double[] chanceByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "How far the dodge moves you to the side, in blocks.", impact = "Higher values put more room between you and the attacker.")
    double stepBlocks = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
