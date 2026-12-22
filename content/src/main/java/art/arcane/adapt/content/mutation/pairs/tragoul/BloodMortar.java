package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * TragOul leading Golemancy, first ability: Soul Siphon healing past your full health mends your most hurt golem
 * nearby first, and what it spends is taken back out of Crimson Tide's blood reservoir.
 */
public final class BloodMortar extends PairAbility<BloodMortar.Config> {
  /** Crimson Tide stores the overflow a tick or so after the hit; the draw comes after it. */
  private static final long RESERVOIR_DELAY_TICKS = 2L;

  private final OverflowHealWindow window = new OverflowHealWindow();

  public BloodMortar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_nether_bricks"));
    requires(TragoulSoulSiphon.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemHealthPerPointByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef dealer = OverflowHeal.dealer(e);
    if (dealer == null || !(e.entity() instanceof LivingRef victim) || getActiveLevel(dealer) <= 0) {
      return;
    }
    double overflow = OverflowHeal.siphonOverflow(dealer, e, victim);
    if (overflow <= 0D) {
      return;
    }
    boolean farmed = Mutations.farmed(dealer, victim);
    if (window.open(dealer.uuid())) {
      if (!farmed) {
        mend(dealer, getActiveLevel(dealer), overflow);
      }
      return;
    }
    fire(dealer, null, dealer.location(), farmed, new Overflow(overflow));
  }

  @Override
  public Outcome run(BlockUse use) {
    Overflow overflow = context(Overflow.class);
    PlayerRef player = use.player();
    if (overflow == null || !mend(player, use.level(), overflow.health())) {
      return Outcome.MISSED;
    }
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    window.clear();
    super.unregister();
  }

  private boolean mend(PlayerRef player, int level, double overflow) {
    MobRef golem = mostHurtGolem(player, byLevel(getConfig().reachByLevel, level));
    if (golem == null) {
      return false;
    }
    double perPoint = byLevel(getConfig().golemHealthPerPointByLevel, level);
    double healed = Math.min(golem.maxHealth() - golem.health(), overflow * perPoint);
    golem.setHealth(golem.health() + healed);
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (tide != null && healed > 0D) {
      double spent = healed / perPoint;
      AdaptApi.scheduler().runEntity(player, () -> tide.draw(player, spent), RESERVOIR_DELAY_TICKS);
    }
    TragoulCues.play(this, golem.location().add(0D, golem.height() * 0.7D, 0D), TragOulDeclarations.CUE_BLOOD_MORTAR,
        TragoulCues.toward(golem.location().add(0D, golem.height() * 0.7D, 0D), player.location().add(0D, 1D, 0D))
            .entity("from", player.uuid()).entity("golem", golem.uuid()).number("healed", healed).build(),
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx
            .particle(Particles.DAMAGE_INDICATOR, 3, 0D, 0D, 0D, 0.3D, 0.02D)
            .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.5F, 1.2F));
    return true;
  }

  private static @Nullable MobRef mostHurtGolem(PlayerRef player, double reach) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return null;
    }
    double reachSquared = reach * reach;
    MobRef hurt = null;
    double lowest = 1D;
    for (GolemHandle handle : registry.get().loaded()) {
      MobRef body = handle.entity();
      if (!player.uuid().equals(handle.owner()) || handle.isRetired() || body == null || !body.isValid()
          || body.isDead() || !body.world().equals(player.world())
          || body.location().distanceSquared(player.location()) > reachSquared) {
        continue;
      }
      double maximum = body.maxHealth();
      double fraction = maximum <= 0D ? 1D : body.health() / maximum;
      if (fraction < lowest) {
        lowest = fraction;
        hurt = body;
      }
    }
    return hurt;
  }

  private record Overflow(double health) {
  }

  @ConfigDescription("Soul Siphon healing past your full health mends your most hurt golem nearby first.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golem health mended for each point of spare healing, at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] golemHealthPerPointByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks around you a golem can be to be mended, at levels 1, 2 and 3.", impact = "Higher values reach golems farther off.")
    double[] reachByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Ticks after a golem is mended in which further mending plays no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
