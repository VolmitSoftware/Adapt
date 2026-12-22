package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Unarmed leading Golemancy, second ability: your Unbroken Combo finisher is a signal. Up to four of your combat golems
 * nearby each slam the creature they are fighting, or your target, at once, and every golem hit on a creature feeds your
 * combo.
 */
public final class SquadFinisher extends PairAbility<SquadFinisher.Config> {
  private static final Set<GolemBody> COMBAT = fighters();

  public SquadFinisher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("goat_horn"));
    requires(UnbrokenCombo.ID);
    needs(PlatformNeed.attribute(Attributes.ATTACK_DAMAGE));
  }

  private static Set<GolemBody> fighters() {
    Set<GolemBody> bodies = EnumSet.noneOf(GolemBody.class);
    for (GolemBody body : GolemBody.values()) {
      if (body.fights()) {
        bodies.add(body);
      }
    }
    return bodies;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().slamByLevel, level), 0), 1);
    statLore(v, getConfig().golemCap, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef player) {
      if (e.entity() instanceof LivingRef victim && getActiveLevel(player) > 0) {
        UnbrokenCombo combo = UnarmedKit.combo(player);
        if (combo != null && combo.finished(player, e)) {
          fire(player, victim, victim.location(), false, victim);
        }
      }
      return;
    }
    golemHit(e);
  }

  /** A golem of an online owner with this ability hit a creature the owner may hurt: one combo stack for the owner. */
  private void golemHit(EntityDamageByEntityEvent e) {
    Optional<GolemHandle> golem = UnarmedGolems.of(e.causingEntity());
    if (golem.isEmpty() || !(e.entity() instanceof LivingRef victim) || UnarmedGolems.of(victim).isPresent()) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(golem.get().owner());
    if (owner == null || getActiveLevel(owner) <= 0 || !owner.world().equals(victim.world())
        || owner.location().distanceSquared(golem.get().entity().location()) > getConfig().range * getConfig().range
        || !canDamageTarget(owner, victim)) {
      return;
    }
    if (UnarmedKit.buildCombo(owner)) {
      stackCue(owner, golem.get().entity());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef finished = use.target();
    PlayerRef player = use.player();
    if (finished == null) {
      return Outcome.MISSED;
    }
    List<GolemHandle> golems = new ArrayList<>(UnarmedGolems.near(player.uuid(), player.location(), getConfig().range, COMBAT));
    golems.sort(Comparator.comparingDouble((GolemHandle g) -> g.entity().location().distanceSquared(player.location())));
    int slams = 0;
    double factor = byLevel(getConfig().slamByLevel, use.level());
    for (GolemHandle golem : golems) {
      if (slams >= getConfig().golemCap) {
        break;
      }
      LivingRef target = targetOf(player, golem.entity(), finished);
      if (target == null) {
        continue;
      }
      slams++;
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(target, () -> slam(player, target, body, factor));
    }
    return slams > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** What the golem is fighting if the owner may hurt it and it is in reach, else the finisher's target. */
  private @Nullable LivingRef targetOf(PlayerRef player, MobRef body, LivingRef finished) {
    LivingRef own = body.target();
    if (usable(player, own) && own.location().sameWorld(body.location())
        && own.location().distanceSquared(body.location()) <= getConfig().range * getConfig().range) {
      return own;
    }
    return usable(player, finished) ? finished : null;
  }

  private boolean usable(PlayerRef player, @Nullable LivingRef target) {
    return target != null && target.isValid() && !target.isDead() && !target.uuid().equals(player.uuid())
        && UnarmedGolems.of(target).isEmpty() && canDamageTarget(player, target);
  }

  private void slam(PlayerRef player, LivingRef target, MobRef body, double factor) {
    if (!usable(player, target) || !body.isValid() || body.isDead()) {
      return;
    }
    double attack = body.hasAttribute(Attributes.ATTACK_DAMAGE) ? body.attributeValue(Attributes.ATTACK_DAMAGE)
        : getConfig().fallbackAttack;
    double scale = target instanceof PlayerRef ? getConfig().playerScale : 1D;
    AbilityDamage.deal(target, attack * factor * scale, player);
    UnarmedPressure.stack(target, UnarmedPressure.WEAKNESS, getConfig().weaknessMaxAmplifier, getConfig().weaknessTicks);
    UnarmedPressure.stack(target, UnarmedPressure.SLOWNESS, getConfig().slownessMaxAmplifier, getConfig().slownessTicks);
    body.swingHand(Hand.MAIN_HAND);
    UnarmedKit.buildCombo(player);
    Vec3 eyes = body.location().position().add(0D, body.height() * 0.8D, 0D);
    Fx.cue(this, target.location().add(0D, 0.1D, 0D), new FxCue(UnarmedDeclarations.cue("squad_finisher"),
            FxArgs.builder().vector("golem", eyes).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 0.9F));
  }

  private void stackCue(PlayerRef owner, EntityRef golem) {
    Loc from = golem.location().add(0D, golem.height() * 0.6D, 0D);
    Vec3 chest = owner.location().position().add(0D, owner.height() * 0.6D, 0D);
    Fx.cue(this, from, new FxCue(UnarmedDeclarations.cue("squad_stack"), FxArgs.builder().vector("player", chest).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, 0.1D, 0.1D, 0.1D, 0.05D, 0D));
  }

  @ConfigDescription("Your finisher makes your combat golems slam their targets at once, and golem hits feed your combo.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each golem's attack its slam deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] slamByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most golems that slam on one finisher.", impact = "Higher values bring more golems into the strike.")
    int golemCap = 4;
    @ConfigDoc(value = "Blocks around you golems must be within to slam, and the farthest a golem's own target may be from it.", impact = "Higher values reach more golems.")
    double range = 16D;
    @ConfigDoc(value = "Share of the slam a player takes where player fighting is allowed.", impact = "Higher values hurt players more.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Highest Weakness amplifier a slam leaves; 0 is Weakness I.", impact = "Higher values weaken slammed creatures more.")
    int weaknessMaxAmplifier = 1;
    @ConfigDoc(value = "Weakness duration after a slam, in ticks.", impact = "Higher values keep them weak longer.")
    int weaknessTicks = 100;
    @ConfigDoc(value = "Highest Slowness amplifier a slam leaves; 0 is Slowness I.", impact = "Higher values slow slammed creatures more.")
    int slownessMaxAmplifier = 2;
    @ConfigDoc(value = "Slowness duration after a slam, in ticks.", impact = "Higher values keep them slow longer.")
    int slownessTicks = 60;
    @ConfigDoc(value = "Attack used when a golem's attack cannot be read.", impact = "Match it to an iron golem's attack.")
    double fallbackAttack = 15D;
  }
}
