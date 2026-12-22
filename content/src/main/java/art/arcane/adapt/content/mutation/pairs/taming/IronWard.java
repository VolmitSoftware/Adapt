package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Golemancy, third ability: whatever hits one of your pets within reach of one of your golems is taunted
 * onto the nearest such golem, which walks out to meet it and returns to its post when the taunt ends. A pet below half
 * health standing beside one of your golems regenerates.
 */
public final class IronWard extends PairAbility<IronWard.Config> {
  private static final Id IRON_HURT = Id.minecraft("entity.iron_golem.hurt");

  private final Map<UUID, Long> taunted = new ConcurrentHashMap<>();

  public IronWard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().tauntTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().regenByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    taunted.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef pet)) {
      return;
    }
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (!(attacker instanceof MobRef) || attacker.isDead() || PetEvents.ownedBy(attacker, owner)
        || OwnedGolems.ownedBy(attacker, owner.uuid()) || gated(attacker)) {
      return;
    }
    fire(owner, attacker, attacker.location(), false, e);
  }

  private boolean gated(LivingRef attacker) {
    Long last = taunted.get(attacker.uuid());
    return last != null && AdaptApi.clock().millis() - last < getConfig().perAttackerMillis;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef owner = use.player();
    if (hit == null || !(use.target() instanceof MobRef attacker) || !(hit.entity() instanceof LivingRef pet) || gated(attacker)
        || isProtectedFriendly(owner, attacker) || !TargetRules.harmable(this, owner, attacker) || TargetRules.claimed(attacker)) {
      return Outcome.MISSED;
    }
    GolemHandle guard = OwnedGolems.nearest(owner, pet.location(), getConfig().golemRadius, (GolemHandle handle) -> true);
    MobRef golem = guard == null ? null : guard.entity();
    if (golem == null || !golem.isValid()) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    int ticks = byLevel(getConfig().tauntTicksByLevel, use.level());
    taunted.put(attacker.uuid(), now);
    prune(now);
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (!attacker.commandAttack(golem, ticks)) {
        attacker.setTarget(golem);
      }
    });
    GolemancyRuntime.brain(golem).ifPresent((GolemBrain brain) -> brain.command(attacker, now + ticks * 50L));
    cue(golem.location(), new FxCue(TamingDeclarations.CUE_IRON_WARD, FxArgs.builder().text("kind", "slam")
            .number("tall", golem.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(GuardFx.crack(Id.minecraft("iron_block")), 12, 0D, 0.1D, 0D, 0.6D, 0.1D)
            .chord(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.7F, 1F, IRON_HURT, 0.6F, 0.8F));
    addStat(owner, "taming.iron-ward.taunts", 1);
    return Outcome.QUIET;
  }

  private void prune(long now) {
    if (taunted.size() > getConfig().gateCap) {
      taunted.values().removeIf((Long marked) -> now - marked >= getConfig().perAttackerMillis);
    }
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef owner = data.player();
      if (owner != null && owner.isOnline() && getActiveLevel(owner) > 0 && requirementsMet(owner)) {
        mend(owner);
      }
    }
  }

  /** Each awake golem of the owner heals the hurt pets beside it. */
  private void mend(PlayerRef owner) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    Collection<GolemHandle> golems = registry.get().loadedOf(owner.uuid());
    double regen = byLevel(getConfig().regenByLevel, getActiveLevel(owner));
    double radius = getConfig().healRadius;
    for (GolemHandle handle : golems) {
      MobRef golem = handle.entity();
      if (golem == null || handle.isRetired() || handle.isDormant() || !golem.isValid()) {
        continue;
      }
      AdaptApi.scheduler().runEntity(golem, () -> {
        for (EntityRef near : golem.nearbyEntities(radius, radius, radius)) {
          if (near instanceof LivingRef pet && PetEvents.ownedBy(pet, owner) && hurt(pet) && pet.health() > 0D) {
            pet.heal(regen);
            cue(pet.location(), new FxCue(TamingDeclarations.CUE_IRON_WARD, FxArgs.builder().text("kind", "mend")
                    .number("tall", pet.height()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
                (FxEmitter fallback) -> fallback.burst(Particles.HEART, 2, 0.3D));
          }
        }
      });
    }
  }

  private boolean hurt(LivingRef pet) {
    double max = pet.attributeValue(Attributes.MAX_HEALTH);
    return !pet.isDead() && !Double.isNaN(max) && max > 0D && pet.health() < max * getConfig().healThreshold;
  }

  @ConfigDescription("Creatures that hit your pets near one of your golems turn on the golem, and hurt pets heal beside your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from the pet a golem of yours still guards it, in blocks.", impact = "Higher values let farther golems answer.")
    double golemRadius = 16D;
    @ConfigDoc(value = "How long the attacker is held on the golem, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep the attacker on the golem longer.")
    int[] tauntTicksByLevel = {100, 140, 180};
    @ConfigDoc(value = "Health a hurt pet regenerates each second beside a golem, at levels 1, 2 and 3.", impact = "Higher values heal faster.")
    double[] regenByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How close to a golem a pet must stand to regenerate, in blocks.", impact = "Higher values heal pets standing farther away.")
    double healRadius = 4D;
    @ConfigDoc(value = "Share of its maximum health a pet must be below to regenerate. 0.5 is half.", impact = "Higher values heal pets sooner.")
    double healThreshold = 0.5D;
    @ConfigDoc(value = "Minimum milliseconds between taunts of the same attacker.", impact = "Higher values taunt the same attacker less often.")
    long perAttackerMillis = 5_000L;
    @ConfigDoc(value = "Attacker entries kept before expired ones are dropped.", impact = "Higher values keep more history.")
    int gateCap = 256;
  }
}
