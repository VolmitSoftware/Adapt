package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.taming.PetBites;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TamingBattleBond;
import art.arcane.adapt.content.adaptation.taming.TamingPreferences;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Blocking, third ability: every hit your Mirror Guard cancels sends your pack at the attacker or
 * shooter. Each pet in range leaps in with Battle Bond and a harder bite for a few seconds, and a melee attacker is
 * staggered so the pack lands.
 */
public final class AnsweringPack extends PairAbility<AnsweringPack.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  /** Shooters of shots in flight at a player with this ability, kept until the hit is settled: a cancelled shot is handed to its new owner. */
  private final Map<UUID, LivingRef> shooters = new ConcurrentHashMap<>();
  private Subscription cancelHook = Subscription.NONE;

  public AnsweringPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(MirrorGuard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().biteBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().focusTicks * 50D, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cancelHook = MirrorGuard.onCancel(this::cancelled);
  }

  @Override
  public void unregister() {
    cancelHook.cancel();
    shooters.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void noteShooter(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef shot
        && shot.shooter() instanceof LivingRef shooter && getActiveLevel(player) > 0) {
      shooters.put(shot.uuid(), shooter);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void settled(EntityDamageByEntityEvent e) {
    shooters.remove(e.damager().uuid());
  }

  /** Mirror Guard cancelled {@code hit}: the attacker, or a shot's shooter, is the pack's quarry. */
  void cancelled(PlayerRef player, EntityDamageByEntityEvent hit) {
    LivingRef quarry = shooters.get(hit.damager().uuid());
    if (quarry == null) {
      quarry = BlockingParry.attacker(hit.damager());
    }
    if (getActiveLevel(player) <= 0 || quarry == null || quarry.isDead() || quarry.uuid().equals(player.uuid())
        || TamePets.isOwnedPet(quarry, player.uuid())) {
      return;
    }
    fire(player, quarry, quarry.location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef quarry = use.target();
    PlayerRef player = use.player();
    if (hit == null || quarry == null || isProtectedFriendly(player, quarry) || !canDamageTarget(player, quarry)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<LivingRef> pets = TamePets.combatPets(player, byLevel(getConfig().radiusByLevel, level));
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    stagger(quarry, hit.damager() instanceof LivingRef);
    // PetBites keeps its windows on the wall clock.
    long until = System.currentTimeMillis() + getConfig().focusTicks * 50L;
    double share = byLevel(getConfig().biteBonusByLevel, level);
    TamingBattleBond bond = owned(TamingBattleBond.ID, TamingBattleBond.class);
    boolean speed = bond == null || bond.preferenceEnabled(player, TamingPreferences.SPEED);
    boolean visuals = bond == null || bond.preferenceEnabled(player, TamingPreferences.VISUALS);
    for (LivingRef pet : pets) {
      AdaptApi.scheduler().runEntity(pet, () -> pounce(player, pet, quarry, share, until, speed, visuals));
    }
    ring(player, quarry);
    addStat(player, "taming.answering-pack.pets-sent", pets.size());
    return Outcome.QUIET;
  }

  private void stagger(LivingRef quarry, boolean melee) {
    if (!melee) {
      return;
    }
    if (quarry instanceof PlayerRef) {
      quarry.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerStaggerTicks, 0));
    } else {
      quarry.addEffect(EffectInstance.of(SLOWNESS, getConfig().staggerTicks, 1));
    }
  }

  private void pounce(PlayerRef player, LivingRef pet, LivingRef quarry, double share, long until, boolean speed,
                      boolean visuals) {
    if (!pet.isValid() || pet.isDead() || quarry.isDead() || !pet.location().sameWorld(quarry.location())) {
      return;
    }
    if (pet instanceof MobRef mob) {
      mob.setTarget(quarry);
    }
    TamingBattleBond.applyBuffs(pet, getConfig().bondAmplifier, getConfig().focusTicks, speed, visuals);
    double attack = pet.attributeValue(Attributes.ATTACK_DAMAGE);
    double bonus = (Double.isNaN(attack) || attack <= 0D ? getConfig().fallbackBiteDamage : attack) * share;
    PetBites.markBonus(pet, quarry.uuid(), bonus, getConfig().playerBiteShare, until, false);
    Loc chest = quarry.location().add(0D, quarry.height() * 0.5D, 0D);
    TamePets.leap(pet, chest, getConfig().leapStrength);
    cue(pet.location().add(0D, 0.4D, 0D), new FxCue(TamingDeclarations.CUE_ANSWERING_PACK, FxArgs.builder()
            .text("kind", "leap").vector("direction", chest.position().subtract(pet.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 3, 0.2D));
  }

  /** The bright ring at the shield; it carries the activation sounds. */
  private void ring(PlayerRef player, LivingRef quarry) {
    Hand hand = BlockingShields.isShield(player.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    Loc rim = FxAnchors.shield(player, hand);
    cue(rim, new FxCue(TamingDeclarations.CUE_ANSWERING_PACK, FxArgs.builder().text("kind", "ring")
            .vector("direction", quarry.location().position().subtract(rim.position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 8, 0.4D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.1F, Sounds.ENTITY_WOLF_GROWL, 0.5F, 1F));
  }

  @ConfigDescription("Every hit your Mirror Guard cancels sends your pack at the attacker with Battle Bond and a harder bite.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you pets answer the parry, in blocks, at levels 1, 2 and 3.", impact = "Higher values call pets from farther away.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Extra damage of each bite as a share of the pet's attack damage, at levels 1, 2 and 3.", impact = "Higher values make the pack bite harder.")
    double[] biteBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long the pack keeps its Battle Bond and bite bonus on the quarry, in ticks.", impact = "Higher values keep the pack's edge longer.")
    int focusTicks = 80;
    @ConfigDoc(value = "Battle Bond amplifier the pets get. 0 is tier I.", impact = "Higher values give stronger buffs.")
    int bondAmplifier = 0;
    @ConfigDoc(value = "Slowness II time on a melee attacker that is a mob, in ticks.", impact = "Higher values hold the attacker longer.")
    int staggerTicks = 20;
    @ConfigDoc(value = "Slowness I time on a melee attacker that is a player, in ticks.", impact = "Higher values hold player attackers longer.")
    int playerStaggerTicks = 10;
    @ConfigDoc(value = "Share of the bite bonus a bitten player takes.", impact = "Higher values make the pack hit players harder.")
    double playerBiteShare = 0.5D;
    @ConfigDoc(value = "Attack damage assumed for a pet that reports none.", impact = "Higher values raise the bonus of such pets.")
    double fallbackBiteDamage = 4D;
    @ConfigDoc(value = "Strength of each pet's leap at the quarry.", impact = "Higher values make the leap longer.")
    double leapStrength = 1D;
  }
}
