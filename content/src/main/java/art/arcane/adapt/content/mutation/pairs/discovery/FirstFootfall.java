package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Kinetics, third ability: landing in a biome you have never visited takes away fall damage and
 * gives a Trailblazer speed burst.
 */
public final class FirstFootfall extends PairAbility<FirstFootfall.Config> {
  private final FirstSight landings = new FirstSight("first-footfall");

  public FirstFootfall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(cut(level), 0), 1);
    statLore(v, Format.duration(burstTicks(level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    if (landings.firstBiome(getPlayer(player), player.location())) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double left = e.damage() * (1D - cut(use.level()));
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "speed", Attributes.MOVEMENT_SPEED,
        getConfig().speedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, burstTicks(use.level()));
    cue(player.location(), new FxCue(DiscoveryDeclarations.CUE_FIRST_FOOTFALL,
        FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
            .particle(Particles.dust(new Rgb(173, 221, 120), 0.65F), 3, 0, 0.1, 0, 0.28, 0)
            .sound(Sounds.BLOCK_WOOL_FALL, 0.55F, 0.75F));
    return Outcome.INSTANT;
  }

  double cut(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().fallCutByLevel, level)));
  }

  int burstTicks(int level) {
    return (int) Math.round(getConfig().burstTicks * Math.max(0D, byLevel(getConfig().burstMultiplierByLevel, level)));
  }

  @ConfigDescription("Landing in a biome you have never visited takes away fall damage and gives a speed burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall damage taken away at levels 1, 2 and 3.", impact = "Higher values make first landings safer; 1 removes the damage.")
    double[] fallCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Speed burst length before the level's multiplier, in ticks.", impact = "Higher values keep the burst longer.")
    int burstTicks = 100;
    @ConfigDoc(value = "Speed burst length multiplier at levels 1, 2 and 3.", impact = "Higher values keep the burst longer.")
    double[] burstMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Movement speed added during the burst, as a share.", impact = "Higher values make the burst faster.")
    double speedBonus = 0.4D;
  }
}
