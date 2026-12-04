package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;

/**
 * Axes leading Enchanting, third ability: a throw that would break a Soul Linked axe leaves it at 1 durability, and
 * the axe flies back to your hand after a moment.
 */
public final class LinkedThrow extends PairAbility<LinkedThrow.Config> {
  public LinkedThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(Worldsplitter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().returnMillisByLevel, level), 0), 1);
  }

  /**
   * A throw that broke the axe leaves the hand empty and no recovery stamp behind; the flying copy still carries the
   * axe as it was before the throw.
   */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    AxesKit.Launched ball = AxesKit.justThrown(player);
    ItemRef axe = ball == null ? null : ball.item();
    ItemRef hand = player.inventory().mainHand();
    if (axe == null || !EnchantingSoulVault.linked(axe) || AxesKit.stamped(player, ball.id())
        || (hand != null && !hand.isEmpty())) {
      return;
    }
    fire(player, null, player.location(), false, ball);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Launched ball = context(AxesKit.Launched.class);
    PlayerRef player = use.player();
    if (ball == null || ball.item() == null) {
      return Outcome.MISSED;
    }
    Id held = AxesKit.keep(player, ball.id(), spared(ball.item()));
    if (held == null) {
      return Outcome.MISSED;
    }
    long ticks = Math.max(1L, byLevel(getConfig().returnMillisByLevel, use.level()) / 50L);
    EntityRef flying = ball.entity();
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      Loc at = flying.isValid() ? flying.location() : null;
      if (AxesKit.deliver(player, held)) {
        returnFx(player, ball.ball() == null ? at : null);
      }
    }, ticks)) {
      AxesKit.deliver(player, held);
    }
    return Outcome.INSTANT;
  }

  /** The soul tether from where a modded axe flies, or the sculk burst at the hand. */
  private void returnFx(PlayerRef player, Loc from) {
    Runnable burst = () -> fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.SCULK_SOUL, 8, 0.3D)
        .sound(Sounds.ITEM_TRIDENT_RETURN, 0.6F, 0.8F);
    if (from == null) {
      burst.run();
      return;
    }
    Loc eye = player.eyeLocation();
    AxesKit.cue(this, from, AxesDeclarations.CUE_SOUL_TETHER, FxArgs.builder()
        .number("x", eye.x() - from.x()).number("y", eye.y() - from.y()).number("z", eye.z() - from.z()).build(),
        FxPriority.TRANSITION, player, burst);
  }

  /** A copy of {@code thrown} with 1 durability left. */
  static ItemRef spared(ItemRef thrown) {
    ItemRef saved = thrown.copy();
    int durability = saved.maxDamage() > 0 ? saved.maxDamage()
        : AdaptApi.platform().host().items().maxDurability(saved.type());
    saved.setDamage(Math.max(0, durability - 1));
    return saved;
  }

  @ConfigDescription("A throw that would break a Soul Linked axe leaves it at 1 durability, and it flies back to your hand after a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long before the saved axe comes back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values bring it back sooner.")
    long[] returnMillisByLevel = {4_000L, 3_000L, 2_000L};
  }
}
