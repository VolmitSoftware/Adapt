package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Agility, first ability: your pack runs like you do. A running pet sidesteps arrows at your
 * Untouchable rate, a pet shrugs off falls Untouchable would roll for you, Blood Bond's intercept reaches farther, and
 * every intercept sends you sprinting with Untouchable's burst.
 */
public final class QuickstepPack extends PairAbility<QuickstepPack.Config> {
  private static final Id WOOL_STEP = Id.minecraft("block.wool.step");
  private static final Id WHISK = Id.minecraft("entity.player.attack.nodamage");
  private static final double SAFE_FALL_BLOCKS = 3D;

  private final ReachIntercepts reach = new ReachIntercepts(this);
  private Subscription interceptHook = Subscription.NONE;

  public QuickstepPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(Untouchable.ID, BloodBond.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().dodgeShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().reachBlocksByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    interceptHook = BloodBond.onIntercept(this::intercepted);
  }

  @Override
  public void unregister() {
    interceptHook.cancel();
    super.unregister();
  }

  /** A shot at a running pet: rolls Untouchable's dodge chance scaled by this ability's share. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef)) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    Untouchable untouchable = untouchable();
    if (owner == null || untouchable == null || !moving((LivingRef) e.entity())) {
      return;
    }
    int level = getActiveLevel(owner);
    int untouchableLevel = untouchable.getActiveLevel(owner);
    if (level > 0 && untouchableLevel > 0 && ThreadLocalRandom.current().nextDouble()
        < untouchable.getDodgeChance(untouchableLevel) * byLevel(getConfig().dodgeShareByLevel, level)) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false, e);
    }
  }

  /** A fall that hurts a pet: cancelled when it is shorter than Untouchable's roll limit. */
  @Handle(priority = EventPriority.HIGH)
  public void onFall(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    Untouchable untouchable = untouchable();
    if (owner == null || untouchable == null || getActiveLevel(owner) <= 0) {
      return;
    }
    float tracked = e.entity().fallDistance();
    double height = tracked > 0F ? tracked : e.damage() + SAFE_FALL_BLOCKS;
    if (height <= untouchable.getMaxRolledFall(untouchable.getActiveLevel(owner))) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false, e);
    }
  }

  /** A shot at the owner Blood Bond let through: a pet beyond Blood Bond's own reach may still take it. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void onShotAtYou(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0 && TamePets.nearest(player, PetEvents.guardRadius(), (LivingRef pet) -> true) == null) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    if (hit instanceof EntityDamageByEntityEvent shot && use.target() == null) {
      return reach.leap(shot, byLevel(getConfig().reachBlocksByLevel, use.level()), getConfig().leapStrength)
          ? Outcome.QUIET : Outcome.MISSED;
    }
    if (hit == null || !(use.target() instanceof LivingRef pet)) {
      return Outcome.MISSED;
    }
    hit.setCancelled(true);
    if (hit.cause() == DamageCause.FALL) {
      return Outcome.QUIET;
    }
    sidestep(owner, pet, (EntityDamageByEntityEvent) hit);
    return Outcome.QUIET;
  }

  private void sidestep(PlayerRef owner, LivingRef pet, EntityDamageByEntityEvent shot) {
    Vec3 flight = shot.damager().velocity().withY(0);
    Vec3 dodge = flight.lengthSquared() > 1.0E-4D ? new Vec3(-flight.z(), 0D, flight.x()).normalize()
        : pet.location().direction().withY(0);
    if (flight.lengthSquared() > 1.0E-4D) {
      pet.setVelocity(pet.velocity().add(dodge.multiply(getConfig().nudge).withY(0.15D)));
    }
    Id ground = pet.location().world().blockAt(pet.location().add(0, -0.2D, 0)).type();
    Id step = SpeciesSounds.of(pet.type(), SpeciesSounds.Voice.STEP).orElse(WOOL_STEP);
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_QUICKSTEP,
            FxArgs.builder().vector("direction", dodge).id("species", pet.type()).flag("save", false).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.particle(Particles.CLOUD, 3, 0D, 0.1D, 0D, 0.1D, 0.02D)
            .particle(Particles.SWEEP_ATTACK, 1, 0D, 0.5D, 0D, 0D, 0D)
            .particle(GuardFx.crack(ground), 3, 0D, 0.1D, 0D, 0.2D, 0D)
            .chord(step, step.equals(WOOL_STEP) ? 0.3F : 0.4F, 1F, WHISK, 0.2F, 1.6F));
    if (near(owner, pet, getConfig().dodgeBurstRadius)) {
      burst(owner);
    }
  }

  /** Blood Bond took a shot for {@code owner}, near or far: the pet's streak and Untouchable's burst. */
  private void intercepted(PlayerRef owner, LivingRef pet) {
    if (getActiveLevel(owner) <= 0 || !requirementsMet(owner)) {
      return;
    }
    Loc chest = owner.location().add(0D, 1D, 0D);
    cue(pet.location(), new FxCue(TamingDeclarations.CUE_QUICKSTEP,
            FxArgs.builder().vector("direction", chest.position().subtract(pet.location().position()).normalize())
                .vector("target", chest.position()).id("species", pet.type()).flag("save", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback.line(Particles.CLOUD, chest.x() - pet.location().x(),
            chest.y() - pet.location().y(), chest.z() - pet.location().z(), 8)
            .sound(WHISK, 0.3F, 1.6F));
    burst(owner);
  }

  private void burst(PlayerRef owner) {
    Untouchable untouchable = untouchable();
    if (untouchable != null) {
      untouchable.burst(owner);
    }
  }

  private static boolean near(PlayerRef owner, LivingRef pet, double radius) {
    return pet.location().sameWorld(owner.location()) && pet.location().distanceSquared(owner.location()) <= radius * radius;
  }

  private boolean moving(LivingRef pet) {
    Vec3 velocity = pet.velocity();
    return Math.sqrt((velocity.x() * velocity.x()) + (velocity.z() * velocity.z())) >= getConfig().runSpeed;
  }

  private static @Nullable Untouchable untouchable() {
    Untouchable untouchable = owned(Untouchable.ID, Untouchable.class);
    return untouchable != null && untouchable.isEnabled() ? untouchable : null;
  }

  @ConfigDescription("Running pets sidestep shots at your Untouchable rate, shrug off short falls, and Blood Bond's intercept reaches farther and sends you sprinting.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Untouchable dodge chance a running pet gets, at levels 1, 2 and 3.", impact = "Higher values make pets dodge more shots.")
    double[] dodgeShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "How far a pet can take a shot for you, in blocks, at levels 1, 2 and 3.", impact = "Higher values let farther pets take shots.")
    double[] reachBlocksByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Horizontal speed in blocks per tick from which a pet counts as running.", impact = "Lower values let slower pets dodge.")
    double runSpeed = 0.12D;
    @ConfigDoc(value = "Sideways push a dodging pet gets.", impact = "Higher values move the pet farther aside.")
    double nudge = 0.4D;
    @ConfigDoc(value = "Strength of a far intercept's leap.", impact = "Higher values make the leap longer.")
    double leapStrength = 1.2D;
    @ConfigDoc(value = "How near a dodging pet must be to you for the dodge to give you Untouchable's speed burst, in blocks.", impact = "Higher values let pets farther away send you sprinting.")
    double dodgeBurstRadius = 16D;
  }
}
