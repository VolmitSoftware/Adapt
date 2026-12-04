package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/** Seaborne leading Golemancy, first ability: Storm Strike's lightning arcs to your copper golems and sets off Static Overdrive. */
public final class StormCharge extends PairAbility<StormCharge.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  private final StormWatch storms = new StormWatch();

  public StormCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().overdriveTicksByLevel, level) * 50L, 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    storms.hit(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(LightningStrikeEvent e) {
    StormWatch.Hit hit = storms.struck(e);
    if (hit != null && getActiveLevel(hit.attacker()) > 0) {
      fire(hit.attacker(), null, e.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc strike = use.at();
    int level = use.level();
    if (strike == null) {
      return Outcome.MISSED;
    }
    int charged = 0;
    for (LivingRef golem : SeaborneKit.around(player, player.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (charged >= byLevel(getConfig().golemsByLevel, level)) {
        break;
      }
      if (!GolemBody.COPPER.entityType().equals(golem.type()) || !owned(player, golem)) {
        continue;
      }
      Loc at = golem.location();
      cue(strike.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.STORM_CHAIN, FxArgs.builder().vector("to", at.position().add(0D, 1D, 0D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> ElementLooks.boltRig(this, strike.add(0D, 1D, 0D), at.add(0D, 1D, 0D), 8, new Rgb(225, 130, 80),
          FxKind.AESTHETIC, player));

      golem.world().strikeLightningEffect(at.position());
      SeaborneKit.layer(golem, SeaborneDeclarations.Layers.CHARGED, 0, byLevel(getConfig().overdriveTicksByLevel, level));
      AdaptApi.scheduler().runEntity(golem, () -> golem.addEffect(EffectInstance.of(SPEED,
          byLevel(getConfig().overdriveTicksByLevel, level), getConfig().speedAmplifier)));
      charged++;
    }
    return charged > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean owned(PlayerRef player, LivingRef golem) {
    return GolemancyRuntime.handle(golem).map(GolemHandle::owner).filter(player.uuid()::equals).isPresent();
  }

  @ConfigDescription("Storm Strike's lightning arcs to your copper golems nearby and sets off their Static Overdrive without hurting them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Copper golems charged per strike at levels 1, 2 and 3.", impact = "Higher values charge more golems.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Reach of the arc around you in blocks at levels 1, 2 and 3.", impact = "Higher values charge golems farther away.")
    double[] radiusByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Ticks of overdrive speed at levels 1, 2 and 3.", impact = "Higher values keep golems fast longer.")
    int[] overdriveTicksByLevel = {100, 200, 300};
    @ConfigDoc(value = "Speed amplifier of the overdrive; 1 is Speed II as Static Overdrive gives.", impact = "Higher values make charged golems faster.")
    int speedAmplifier = 1;
  }
}
