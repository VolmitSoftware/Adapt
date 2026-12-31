package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Blocking, first ability: for two seconds after each natural block you break with a pickaxe, the
 * shield in your off hand blocks mob melee and projectile hits as if raised, from behind and the sides, then from every
 * side, and at the top level cuts explosions too. Swapping off the pickaxe or attacking ends the window.
 */
public final class MinersBulwark extends PairAbility<MinersBulwark.Config> {
  private static final Set<DamageCause> BLOCKABLE = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private static final Set<DamageCause> EXPLOSIONS = EnumSet.of(DamageCause.BLOCK_EXPLOSION, DamageCause.ENTITY_EXPLOSION);
  private static final Id STONE = Id.minecraft("stone");
  private final Map<UUID, Guard> guards = new ConcurrentHashMap<>();

  public MinersBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    double arc = byLevel(getConfig().arcDegreesByLevel, level);
    statLore(v, Format.f(arc, 0) + "\u00B0", 1);
  }

  /** The window, then the rock the break cleared, which the impact dust is drawn from. */
  private record Guard(long until, Id rock) {
  }

  /** An explosion the shield cuts instead of blocking. */
  private record Blast(EntityDamageEvent hit) {
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand())
        || !PickaxeSignals.ownNaturalBreak(e)) {
      return;
    }
    guards.put(player.uuid(), new Guard(AdaptApi.clock().tick() + getConfig().windowTicks, e.block().type()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    if (!ItemKinds.isPickaxe(e.player().inventory().item(e.newSlot()))) {
      guards.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    guards.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef striker && !AbilityDamage.dealing()) {
      guards.remove(striker.uuid());
    }
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || !BLOCKABLE.contains(e.cause())) {
      return;
    }
    LivingRef source = BlockingParry.attacker(e.damager());
    Guard guard = live(player);
    if (guard == null || source == null || source.uuid().equals(player.uuid())
        || (getConfig().mobsOnly && source instanceof PlayerRef)
        || (player.isBlocking() && BlockingShields.inFront(player, e.damager()))
        || !inArc(player, e.damager(), byLevel(getConfig().arcDegreesByLevel, getActiveLevel(player)))) {
      return;
    }
    fire(player, source, player.location(), Mutations.farmed(player, source), e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || !EXPLOSIONS.contains(e.cause())
        || live(player) == null || getActiveLevel(player) < getConfig().explosionCutLevel) {
      return;
    }
    fire(player, null, player.location(), false, new Blast(e));
  }

  /** The player's open window while the pickaxe is in the main hand and a usable shield is in the off hand. */
  private Guard live(PlayerRef player) {
    Guard guard = guards.get(player.uuid());
    if (guard == null || getActiveLevel(player) <= 0) {
      return null;
    }
    ItemRef shield = player.inventory().offHand();
    if (guard.until() < AdaptApi.clock().tick() || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || !BlockingShields.isShield(shield) || player.hasCooldown(BlockingShields.SHIELD)
        || player.hasCooldown(shield.type())) {
      return null;
    }
    return guard;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Guard guard = live(player);
    Blast blast = context(Blast.class);
    if (guard == null) {
      return Outcome.MISSED;
    }
    if (blast != null) {
      if (!ShieldAbility.Guard.takeOnShield(this, player, getConfig().explosionWear)) {
        return Outcome.MISSED;
      }
      blast.hit().setDamage(blast.hit().damage() * (1D - getConfig().explosionCut));
      show(player, guard.rock(), player.location().direction().multiply(-1D));
      return Outcome.QUIET;
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    ItemRef shield = player.inventory().offHand();
    if (hit == null || !shield.isUnbreakable() && shield.maxDamage() - shield.damage() <= 1
        || !BlockingShields.blockAs(this, player, hit, shield, 0L)) {
      return Outcome.MISSED;
    }
    if (hit.damager() instanceof LivingRef striker && ItemKinds.isAxe(striker.equipment(EquipmentSlot.MAIN_HAND))) {
      player.setCooldown(BlockingShields.SHIELD, getConfig().axeDisableTicks);
    }
    Vec3 toward = hit.damager().location().position().subtract(player.location().position()).withY(0D);
    show(player, guard.rock(), toward.lengthSquared() < 1.0E-6D ? player.location().direction().multiply(-1D) : toward.normalize());
    return Outcome.QUIET;
  }

  /** The shield flicks into view for four ticks and rock dust puffs off the impact. */
  private void show(PlayerRef player, Id rock, Vec3 toward) {
    ItemRef shield = player.inventory().offHand();
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(PickaxesDeclarations.LAYER_SLUNG_SHIELD).item(shield.copy())
          .forTicks(getConfig().flickTicks));
    }
    Vec3 impact = toward.multiply(getConfig().impactReach);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(rock);
    cue(player.location().add(0D, getConfig().impactHeight, 0D), new FxCue(PickaxesDeclarations.CUE_BULWARK_BLOCK,
            FxArgs.builder().id("block", rock).vector("direction", toward).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(state), 6, impact.x(), 0D, impact.z(), 0.15D, 0.05D));
  }

  /** Whether {@code source} lies within {@code degrees} of straight behind the player, level with the ground. */
  static boolean inArc(PlayerRef player, EntityRef source, double degrees) {
    if (degrees >= 360D) {
      return true;
    }
    Vec3 back = player.location().direction().withY(0D).multiply(-1D);
    Vec3 toward = source.location().position().subtract(player.location().position()).withY(0D);
    if (back.lengthSquared() < 1.0E-6D || toward.lengthSquared() < 1.0E-6D) {
      return true;
    }
    return back.normalize().dot(toward.normalize()) > Math.cos(Math.toRadians(degrees / 2D));
  }

  @ConfigDescription("For two seconds after each natural block you mine with a pickaxe, the off-hand shield blocks mob hits as if raised.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after a natural pickaxe break that the shield keeps guarding.", impact = "Higher values guard longer between breaks.")
    long windowTicks = 40L;
    @ConfigDoc(value = "Degrees around straight behind you that the shield covers at levels 1, 2 and 3; 360 is every direction.", impact = "Higher values leave fewer blind angles.")
    double[] arcDegreesByLevel = {240D, 360D, 360D};
    @ConfigDoc(value = "Lowest level at which the shield also cuts explosion damage.", impact = "Lower values give explosion cover sooner.")
    int explosionCutLevel = 3;
    @ConfigDoc(value = "Share of explosion damage the shield cuts at and above the explosion level.", impact = "Higher values make blasts safer.")
    double explosionCut = 0.75D;
    @ConfigDoc(value = "Shield durability an explosion cut wears off.", impact = "Higher values make blast cover cost more shield.")
    int explosionWear = 10;
    @ConfigDoc(value = "Ticks the shield stays disabled after an axe-wielding mob strikes it.", impact = "Higher values punish axe mobs harder.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Only hits from mobs are blocked; players still need a raised shield.", impact = "Turning it off lets the window block player attacks too.")
    boolean mobsOnly = true;
    @ConfigDoc(value = "Ticks the shield shows in view after a block.", impact = "Higher values keep the flick on screen longer.")
    int flickTicks = 4;
    @ConfigDoc(value = "Blocks from you to the rock dust at the impact.", impact = "Higher values put the dust farther out.")
    double impactReach = 0.7D;
    @ConfigDoc(value = "Blocks above your feet where the impact cue is anchored.", impact = "Higher values lift the dust toward your head.")
    double impactHeight = 1.2D;
  }
}
