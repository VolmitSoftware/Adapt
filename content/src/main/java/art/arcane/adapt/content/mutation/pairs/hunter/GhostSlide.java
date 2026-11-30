package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Agility, third ability: while Vanishing Step keeps you invisible, a Slipstream slide carries you
 * further, and every mob you slide past loses track of you.
 */
public final class GhostSlide extends PairAbility<GhostSlide.Config> {
  public GhostSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(player, () -> slid(player), 1L);
    }
  }

  /** Fires for the player when a Slipstream slide is under way while Vanishing Step keeps them invisible. */
  void slid(PlayerRef player) {
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if ((player.isInvisible() || player.hasEffect(HunterKit.INVISIBILITY)) && slipstream != null && slipstream.isEnabled()
        && slipstream.sliding(player)) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 velocity = player.velocity();
    double factor = 1D + byLevel(getConfig().longerByLevel, use.level());
    player.setVelocity(new Vec3(velocity.x() * factor, velocity.y(), velocity.z() * factor));
    for (int tick = 0; tick <= getConfig().slideTicks; tick += 2) {
      AdaptApi.scheduler().runEntity(player, () -> shake(player), tick);
    }
    return Outcome.INSTANT;
  }

  private void shake(PlayerRef player) {
    double radius = getConfig().passRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
        }
      }
    }
  }

  @ConfigDescription("An invisible Slipstream slide carries you further and shakes off every mob you pass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much further the slide carries you at levels 1, 2 and 3.", impact = "Higher values slide farther.")
    double[] longerByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "How long passing mobs are shaken off after the slide starts, in ticks.", impact = "Higher values cover longer slides.")
    int slideTicks = 20;
    @ConfigDoc(value = "How close a mob must be to lose track of you, in blocks.", impact = "Higher values shake off mobs farther from your path.")
    double passRadius = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
