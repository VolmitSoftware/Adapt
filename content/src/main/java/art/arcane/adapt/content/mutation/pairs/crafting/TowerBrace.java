package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crafting leading Blocking, second ability: planted in Bastion Stance with a shield you crafted, the shield takes hits
 * from the side, then from every side, at double wear. At the top level a shot blocked off the front arc is turned away.
 */
public final class TowerBrace extends PairAbility<TowerBrace.Config> {
  private static final Set<DamageCause> BLOCKABLE = EnumSet.of(DamageCause.ENTITY_ATTACK,
      DamageCause.ENTITY_SWEEP_ATTACK, DamageCause.PROJECTILE);
  private final Map<UUID, Planted> planted = playerState();
  private final Map<UUID, Watch> watches = playerState();

  public TowerBrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
    requires(BlockingBastionStance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arcDegreesByLevel, level)) + "°", 1);
    statLore(v, Format.f(getConfig().wearMultiplier) + "x", 2);
    statLore(v, onOff(level >= getConfig().deflectFromLevel), 3);
  }

  @Override
  public void unregister() {
    for (Watch watch : watches.values()) {
      watch.task().cancel();
    }
    watches.clear();
    planted.clear();
    super.unregister();
  }

  /** Where the player last planted their feet and the tick they did; a move of the still distance replants them. */
  /** Shields carry no crafter mark from Masterwork's stamp, which covers tools, weapons and armor only. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && BlockingShields.isShield(result) && Forging.crafter(result) == null
        && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      Forging.stamp(marked, e.player());
      e.setResult(marked);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    Loc to = e.to();
    Planted at = planted.get(e.player().uuid());
    if (at == null || !at.world().equals(to.world()) || at.position().distance(to.position()) >= getConfig().stillBlocks) {
      planted.put(e.player().uuid(), new Planted(to.world(), to.position(), now()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action().isRightClick() && BlockingShields.isShield(e.item())) {
      watch(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      watch(e.player());
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender) || !BLOCKABLE.contains(e.cause()) || e.damage() <= 0D
        || getActiveLevel(defender) <= 0 || BlockingShields.inFront(defender, e.damager()) || !braced(defender)) {
      return;
    }
    ItemRef shield = BlockingShields.preferred(defender);
    if (defender.hasCooldown(BlockingShields.SHIELD) || defender.hasCooldown(shield.type())
        || shield.maxDamage() - shield.damage() <= 1) {
      return;
    }
    fire(defender, e.damager() instanceof LivingRef living ? living : null, defender.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef defender = use.player();
    if (hit == null || hit.isCancelled() || !withinArc(defender, hit.damager(), use.level())) {
      return Outcome.MISSED;
    }
    if (hit.damager() instanceof LivingRef attacker && ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND))) {
      defender.setCooldown(BlockingShields.preferred(defender).type(), getConfig().axeDisableTicks);
      defender.stopUsingItem();
      return Outcome.MISSED;
    }
    double damage = hit.damage();
    hit.setCancelled(true);
    ShieldAbility.Guard.blockedFromArc(this, defender, hit);
    if (getConfig().wearMultiplier > 1) {
      ShieldAbility.Guard.takeOnShield(this, defender, damage * (getConfig().wearMultiplier - 1));
    }
    boolean deflected = hit.damager() instanceof ProjectileRef shot && use.level() >= getConfig().deflectFromLevel
        && deflect(defender, shot);
    Vec3 from = hit.damager().location().position().subtract(defender.location().position()).withY(0D);
    cue(defender, new FxCue(CraftingPairCues.TOWER_BRACE, FxArgs.builder().text("kind", "block")
            .vector("from", from).flag("deflect", deflected).build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender,
        (FxEmitter fx) -> fx.burst(GuardFx.crack(Id.minecraft("iron_block")), 4, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, (float) getConfig().sideBlockPitch));
    return Outcome.QUIET;
  }

  /** Sends a blocked shot back the way it came, a tick later so the game's own bounce does not undo it. */
  private boolean deflect(PlayerRef defender, ProjectileRef shot) {
    Vec3 away = shot.location().position().subtract(defender.location().position()).withY(0D);
    if (away.lengthSquared() < 1.0E-6D || !shot.isValid()) {
      return false;
    }
    double speed = Math.max(getConfig().minDeflectSpeed, shot.velocity().length() * getConfig().deflectShare);
    Vec3 velocity = away.normalize().multiply(speed).add(0D, getConfig().deflectLift, 0D);
    return AdaptApi.scheduler().runEntity(shot, () -> {
      if (shot.isValid()) {
        shot.setVelocity(velocity);
      }
    }, 1L);
  }

  /** Bastion Stance held with a shield the player crafted, feet planted for the still time. */
  boolean braced(PlayerRef player) {
    BlockingBastionStance stance = PairAbility.owned(BlockingBastionStance.ID, BlockingBastionStance.class);
    if (stance == null || !stance.holds(player, Parents.level(player, BlockingBastionStance.ID))
        || !Forging.craftedBy(BlockingShields.preferred(player), player)) {
      return false;
    }
    Planted at = planted.get(player.uuid());
    return at == null || now() - at.tick() >= getConfig().stillTicks;
  }

  /** Whether {@code source} stands within the level's arc of the player's facing, judged level as a shield is. */
  private boolean withinArc(PlayerRef player, EntityRef source, int level) {
    double arc = byLevel(getConfig().arcDegreesByLevel, level);
    Vec3 look = player.location().direction().withY(0D);
    Vec3 toward = source.location().position().subtract(player.location().position()).withY(0D);
    if (look.lengthSquared() < 1.0E-6D || toward.lengthSquared() < 1.0E-6D) {
      return true;
    }
    double degrees = Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, look.normalize().dot(toward.normalize())))));
    return degrees <= arc;
  }

  /** Watches a player in Bastion Stance so the brace ring shows when their feet set; ends with the stance. */
  private void watch(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || watches.containsKey(player.uuid())) {
      return;
    }
    UUID id = player.uuid();
    boolean[] shown = {false};
    TaskHandle task = AdaptApi.scheduler().repeatEntity(player, () -> {
      BlockingBastionStance stance = PairAbility.owned(BlockingBastionStance.ID, BlockingBastionStance.class);
      if (!player.isOnline() || stance == null || !stance.holds(player, Parents.level(player, BlockingBastionStance.ID))) {
        Watch done = watches.remove(id);
        if (done != null) {
          done.task().cancel();
        }
        return;
      }
      boolean now = braced(player);
      if (now && !shown[0]) {
        braceRing(player);
      }
      shown[0] = now;
    }, 1L, getConfig().watchTicks, () -> watches.remove(id));
    if (task != null) {
      watches.put(id, new Watch(task));
    }
  }

  private void braceRing(PlayerRef player) {
    cue(player, new FxCue(CraftingPairCues.TOWER_BRACE, FxArgs.builder().text("kind", "brace")
            .vector("from", Vec3.ZERO).flag("deflect", false).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.ring(GuardFx.crack(Id.minecraft("iron_block")), getConfig().ringRadius, 10, 0.1D));
    GuardFx.packCard(this, player.location().add(0D, 0.1D, 0D), player, PackLook.EDGE_RING, SkillMaterial.BLOCKING_SLATE,
        getConfig().ringRadius * 2D, GuardFx.facing(new Vec3(0D, 1D, 0D)), getConfig().ringTicks, (PlayerRef viewer) -> true);
  }

  private static long now() {
    return AdaptApi.platform().host().currentTick();
  }

  /** Where and when a player's feet last set. */
  private record Planted(WorldRef world, Vec3 position, long tick) {
  }

  private record Watch(TaskHandle task) {
  }

  @ConfigDescription("Planted in Bastion Stance with a shield you crafted, your shield blocks hits from the side, then from every side, at extra wear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Degrees from your facing within which a hit is blocked at levels 1, 2 and 3; 180 covers every side.", impact = "Higher values cover more of your back.")
    double[] arcDegreesByLevel = {135D, 180D, 180D};
    @ConfigDoc(value = "Shield wear for a side or rear block, as a multiple of a front block's.", impact = "Higher values wear the shield faster.")
    int wearMultiplier = 2;
    @ConfigDoc(value = "Level from which a shot blocked off the front arc is turned away from you.", impact = "Lower values deflect shots at lower levels.")
    int deflectFromLevel = 3;
    @ConfigDoc(value = "Blocks your feet may drift before the brace drops.", impact = "Higher values allow more shuffling while braced.")
    double stillBlocks = 0.2D;
    @ConfigDoc(value = "Ticks your feet must stay set before the brace holds.", impact = "Higher values need a longer plant.")
    int stillTicks = 10;
    @ConfigDoc(value = "Ticks an axe hit from the side or back disables the shield for.", impact = "Higher values keep the shield down longer.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Share of a deflected shot's speed it keeps.", impact = "Higher values send shots further.")
    double deflectShare = 0.6D;
    @ConfigDoc(value = "Least speed in blocks per tick a deflected shot leaves with.", impact = "Higher values push slow shots further.")
    double minDeflectSpeed = 0.5D;
    @ConfigDoc(value = "Upward speed added to a deflected shot.", impact = "Higher values lob deflected shots.")
    double deflectLift = 0.15D;
    @ConfigDoc(value = "Pitch of the shield clang for a side or rear block.", impact = "Lower values sound heavier.")
    double sideBlockPitch = 0.7D;
    @ConfigDoc(value = "Ticks between checks for the brace ring while in Bastion Stance.", impact = "Lower values show the ring sooner.")
    int watchTicks = 5;
    @ConfigDoc(value = "Radius in blocks of the brace ring.", impact = "Higher values draw a wider ring.")
    double ringRadius = 0.7D;
    @ConfigDoc(value = "Ticks the brace ring resource pack viewers see is held.", impact = "Higher values keep the ring longer.")
    int ringTicks = 10;
  }
}
