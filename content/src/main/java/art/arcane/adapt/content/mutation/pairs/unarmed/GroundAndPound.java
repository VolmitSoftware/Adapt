package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Hunter, first ability: a mob hurled with Grapple lands carrying Predator Focus stacks for your next
 * punch, and from level 2 a Blood Trail marks it.
 */
public final class GroundAndPound extends HurlAbility<GroundAndPound.Config> {
  private static final Rgb HUNTER_TINT = new Rgb(196, 58, 42);
  private static final Id GLOWING = Id.minecraft("glowing");
  private final Map<UUID, Marked> marked = new ConcurrentHashMap<>();

  public GroundAndPound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!flight.landed()) {
        return false;
      }
      fire(player, target, target.location(), false);
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    marked.put(use.player().uuid(), new Marked(target.uuid(), byLevel(getConfig().stacksByLevel, use.level()),
        System.currentTimeMillis() + getConfig().markMillis));
    if (use.level() >= getConfig().trailLevel
        && !UnarmedFx.outline("unarmed/ground_and_pound", use.player(), target, HUNTER_TINT, getConfig().trailTicks)) {
      target.addEffect(EffectInstance.of(GLOWING, getConfig().trailTicks, 0));
    }
    UnarmedFx.shock(target.location(), 1.5D, 0.3D, use.player());
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("pound_mark"),
        FxArgs.builder().integer("stacks", byLevel(getConfig().stacksByLevel, use.level())).build(), use.player(),
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 6, 0.3D, 0.7D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void punch(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !UnarmedKit.bareHanded(player)) {
      return;
    }
    Marked mark = marked.get(player.uuid());
    if (mark == null || !mark.target().equals(e.entity().uuid())) {
      return;
    }
    marked.remove(player.uuid());
    if (System.currentTimeMillis() <= mark.until()) {
      e.setDamage(e.damage() * HunterRamp.damageMultiplier(mark.stacks() + 1, getConfig().perStackBonus));
    }
  }

  private record Marked(UUID target, int stacks, long until) {
  }

  @ConfigDescription("A mob hurled with Grapple lands carrying Predator Focus stacks for your next punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Predator Focus stacks the landing gives at levels 1, 2 and 3.", impact = "Higher values make the next punch hit harder.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each stack adds, as Predator Focus ramps.", impact = "Match it to Predator Focus's bonus per stack.")
    double perStackBonus = 0.07D;
    @ConfigDoc(value = "Time the stacks wait for your punch, in milliseconds.", impact = "Higher values give longer to follow up.")
    long markMillis = 5000L;
    @ConfigDoc(value = "Level from which the landing also starts a Blood Trail.", impact = "Lower values mark the mob sooner.")
    int trailLevel = 2;
    @ConfigDoc(value = "Ticks the Blood Trail marks the mob.", impact = "Higher values track it longer.")
    int trailTicks = 200;
    @ConfigDoc(value = "Longest a thrown mob is watched for its landing, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 60;
  }
}
