package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Axes, second ability: split them with the axe, switch to the mace, and the next mace blow on that
 * creature lands as a smash from a set height, no fall needed. Sunder stacks on it add weight; a shield the axe hit
 * knocked down leaves a mob stunned or a player's shield down longer.
 */
public final class HewAndHammer extends PairAbility<HewAndHammer.Config> {
  static final Id CUE = Id.adapt("kinetics/hew_and_hammer");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private final Map<UUID, Hew> hews = playerState();
  private final Map<UUID, UUID> armed = playerState();
  private final Map<UUID, Map<UUID, Long>> cooldowns = playerState();
  private final Map<UUID, Boolean> raised = new ConcurrentHashMap<>();

  public HewAndHammer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chipped_anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().perSunderBlocks, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().targetCooldownMillisByLevel, level), 0), 3);
  }

  /** Whether the target held a shield up as the axe hit arrived, read before Shield Splitter or vanilla lowers it. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOWEST)
  public void shieldBefore(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef target && ItemKinds.isAxe(p.inventory().mainHand())
        && getActiveLevel(p) > 0) {
      raised.put(target.uuid(), shieldUp(target));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void axeHit(EntityDamageByEntityEvent e) {
    Boolean shield = e.entity() instanceof LivingRef target ? raised.remove(target.uuid()) : null;
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0) {
      return;
    }
    PlayerRef p = combat.attacker();
    LivingRef target = combat.target();
    hews.put(p.uuid(), new Hew(target.uuid(), AdaptApi.clock().tick(), Boolean.TRUE.equals(shield)));
    armed.remove(p.uuid());
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(CUE, KineticsKit.args(this).integer("phase", 0)
            .vector("direction", target.location().position().subtract(p.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.AXES_BARK, 6, 0.25D, 0.6F)
            .sound(WOOD_HIT, 0.5F, 0.9F));
  }

  /** Paper and the mod loaders: raise the fall before vanilla scores the mace hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    if (e.willAttack() && e.attacked() instanceof LivingRef target) {
      request(e.player(), target);
    }
  }

  /** Spigot posts no pre-attack event: MaceSmash adds the missing smash to this hit at HIGH instead. */
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p
        && e.entity() instanceof LivingRef target && !target.uuid().equals(armed.get(p.uuid()))) {
      request(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void maceHit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    UUID smashed = armed.get(p.uuid());
    if (smashed == null || !smashed.equals(target.uuid())) {
      return;
    }
    armed.remove(p.uuid());
    Hew hew = hews.remove(p.uuid());
    if (!e.isCancelled() && hew != null) {
      fire(p, target, target.location(), false, hew);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Hew hew = context(Hew.class);
    if (hew == null || target == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().targetCooldownMillisByLevel, use.level());
    cooldowns.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(target.uuid(), AdaptApi.clock().millis() + millis);
    if (hew.shield()) {
      if (target instanceof PlayerRef blocker) {
        blocker.setCooldown(SHIELD, blocker.cooldownTicks(SHIELD) + getConfig().playerShieldTicks);
      } else {
        Roots.daze(this, target, getConfig().stunTicks, p);
      }
    }
    Loc feet = target.location();
    double radius = Math.max(1D, target.width() * 2D);
    cue(feet, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).number("radius", radius)
            .id("block", KineticsKit.ground(target).type()).flag("shield", hew.shield()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustRing(SkillMaterial.AXES_BARK, radius, 12, 0.9F)
            .particle(Particles.blockCrack(KineticsKit.ground(target).state()), 10, 0D, 0.1D, 0D, radius * 0.5D, 0.1D)
            .sound(SMASH_HEAVY, 0.9F, 1F));
    HudStatus.cooldown(p, this, millis);
    return Outcome.QUIET;
  }

  /** The smash height the next mace hit on {@code target} counts: the level's height plus the Sunder it carries. */
  double height(int level, int sunderStacks) {
    Config c = getConfig();
    return byLevel(c.heightByLevel, level) + c.perSunderBlocks * Math.min(Math.max(0, sunderStacks), c.maxSunderStacks);
  }

  private void request(PlayerRef p, LivingRef target) {
    Hew hew = hews.get(p.uuid());
    int level = getActiveLevel(p);
    if (hew == null || level <= 0 || !hew.target().equals(target.uuid()) || !ItemKinds.isMace(p.inventory().mainHand())) {
      return;
    }
    if (AdaptApi.clock().tick() - hew.tick() > getConfig().windowTicks) {
      hews.remove(p.uuid(), hew);
      return;
    }
    if (coolingOn(p, target) || !readyToFire(p)) {
      return;
    }
    if (MaceSmash.forceHeight(p, height(level, AxeSunder.stacks(target)))) {
      armed.put(p.uuid(), target.uuid());
    }
  }

  private boolean coolingOn(PlayerRef p, LivingRef target) {
    Map<UUID, Long> mine = cooldowns.get(p.uuid());
    Long until = mine == null ? null : mine.get(target.uuid());
    return until != null && until > AdaptApi.clock().millis();
  }

  private static boolean shieldUp(LivingRef target) {
    if (target instanceof PlayerRef blocker) {
      return blocker.isBlocking();
    }
    return target.isHandRaised() && (SHIELD.equals(target.equipment(EquipmentSlot.OFF_HAND).type())
        || SHIELD.equals(target.equipment(EquipmentSlot.MAIN_HAND).type()));
  }

  /** An axe hit waiting for its mace: the creature, the tick it landed and whether it found a shield up. */
  record Hew(UUID target, long tick, boolean shield) {
  }

  @ConfigDescription("Hit with an axe, then switch to your mace: the next mace hit on that target is a smash, no fall needed. Sunder adds weight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the axe hit the mace hit must land in.", impact = "Higher values give a slower swap time.")
    int windowTicks = 30;
    @ConfigDoc(value = "Smash height the mace hit counts at levels 1, 2 and 3, in blocks.", impact = "Higher values make the finisher hit harder.")
    double[] heightByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Extra smash height per Sunder stack on the target, in blocks.", impact = "Higher values reward sundering first.")
    double perSunderBlocks = 1D;
    @ConfigDoc(value = "Most Sunder stacks that add height.", impact = "Higher values let heavy sundering add more.")
    int maxSunderStacks = 4;
    @ConfigDoc(value = "Time before the same creature can be smashed this way again at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make it a rarer finisher.")
    long[] targetCooldownMillisByLevel = {5_000L, 4_000L, 3_000L};
    @ConfigDoc(value = "Stun on a mob whose shield the axe hit knocked down, in ticks.", impact = "Higher values hold the mob longer.")
    int stunTicks = 10;
    @ConfigDoc(value = "Extra shield cooldown on a player whose shield the axe hit knocked down, in ticks.", impact = "Higher values keep their guard down longer.")
    int playerShieldTicks = 40;
  }
}
