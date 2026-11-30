package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Axes leading Enchanting, third ability: a Soul Linked axe that misses flies back to your hand after a moment. */
public final class LinkedThrow extends PairAbility<LinkedThrow.Config> {
  public LinkedThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().returnMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef player = AxesKit.thrower(ball);
    ItemRef axe = ball.item();
    if (player == null || e.hitEntity() != null || getActiveLevel(player) <= 0 || axe == null
        || !axe.data().has(EnchantingSoulVault.TOKEN_KEY)) {
      return;
    }
    fire(player, null, ball.location(), false, ball);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef ball = context(ProjectileRef.class);
    PlayerRef player = use.player();
    Id held = ball == null ? null : AxesKit.hold(player, ball.uuid());
    if (held == null) {
      return Outcome.MISSED;
    }
    long ticks = Math.max(1L, byLevel(getConfig().returnMillisByLevel, use.level()) / 50L);
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      if (AxesKit.deliver(player, held)) {
        fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .burst(Particles.SCULK_SOUL, 8, 0.3D)
            .sound(Sounds.ITEM_TRIDENT_RETURN, 0.6F, 0.8F);
      }
    }, ticks)) {
      AxesKit.deliver(player, held);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Soul Linked axe that misses its throw flies back to your hand after a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long before the axe comes back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values bring it back sooner.")
    long[] returnMillisByLevel = {4_000L, 3_000L, 2_000L};
  }
}
