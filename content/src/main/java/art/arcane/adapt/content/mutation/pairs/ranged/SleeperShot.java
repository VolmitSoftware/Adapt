package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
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
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.ranged.RangedBows;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.RangedSnares;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Ranged leading Excavation, second ability: a bow or crossbow arrow that lands in soft ground without hitting a
 * creature burrows in and stays armed. The next hostile to step on its block or the eight around it takes the arrow
 * from below as Pinning Shot holds it. Nothing in the world is dug or placed; the arrow is a record that surfaces as an
 * ordinary arrow when it fires, expires or is dropped back.
 */
public final class SleeperShot extends PairAbility<SleeperShot.Config> {
  private static final Id SOURCE = Id.adapt("ranged-excavation/sleeper_shot");
  private static final ThreadLocal<UUID> ERUPTING = new ThreadLocal<>();
  private static final double STAND_BELOW = 0.3D;
  private static final double STAND_ABOVE = 1.5D;
  private static final double COLUMN_HEIGHT = 2.5D;
  private final SleeperStore store = new SleeperStore();

  public SleeperShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
    setInterval(250);
  }

  @Override
  public boolean hasTickDemand() {
    return !store.isEmpty();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration((long) (byLevel(getConfig().lifeTicksByLevel, level) * 50L), 0), 1);
    statLore(v, byLevel(getConfig().armedByLevel, level), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level) - 1D, 0), 3);
    statLore(v, Format.duration(byLevel(getConfig().pinTicksByLevel, level) * 50L, 1), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    ProjectileRef arrow = e.projectile();
    if (player == null || !arrow.isValid() || RangedProjectiles.isCopy(arrow) || !ExcavationSoftFall.isSoftGround(e.hitBlock().type())
        || getActiveLevel(player) <= 0 || XpProvenance.isPlayerPlaced(e.hitBlock())) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  /** Lets the eruption's damage past a raised shield; only the eruption's own blow is changed. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    UUID victim = ERUPTING.get();
    if (victim != null && victim.equals(e.entity().uuid()) && e.blockedDamage() > 0D) {
      e.setIgnoreReductions(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    dropAll(store.of(e.player().uuid()), e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    dropAll(store.of(e.player().uuid()), e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    dropAll(store.inWorld(e.player().uuid(), e.from().uid()), e.player());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      dropAll(store.in(e.world().uid(), e.chunk().x(), e.chunk().z()), null);
    }
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    dropAll(store.all(), null);
    store.clear();
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null || !canBlockBreak(player, e.hitBlock().location())) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    BlockRef block = e.hitBlock();
    double damage = Math.min(Math.ceil(arrow.velocity().length() * arrow.damage()), cap(player));
    long now = AdaptApi.clock().tick();
    SleeperStore.Armed armed = new SleeperStore.Armed(player.uuid(), block.world().uid(), block.location().blockPos(),
        arrow.location(), Math.max(1D, damage), arrow.pickupRule(), arrow.snapshot(), arrow.item(),
        now + byLevel(getConfig().lifeTicksByLevel, use.level()), now + getConfig().puffTicks);
    SleeperStore.Armed retired = store.add(armed, byLevel(getConfig().armedByLevel, use.level()));
    arrow.remove();
    if (retired != null) {
      surface(retired, player);
    }
    Id ground = block.type();
    cue(top(armed), new FxCue(RangedPairCues.SLEEPER_SHOT, FxArgs.builder().id("block", ground).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(block.state()), 6, 0.1D, 0.1D, 0.1D, 0.02D, 0.05D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.5F, 0.7F));
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (SleeperStore.Armed armed : store.all()) {
      AdaptApi.scheduler().runAt(armed.surface, () -> scan(armed));
    }
  }

  private void scan(SleeperStore.Armed armed) {
    long now = AdaptApi.clock().tick();
    PlayerRef owner = AdaptApi.platform().host().player(armed.owner);
    if (now >= armed.expiresTick || owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0) {
      if (store.remove(armed) != null) {
        surface(armed, owner);
      }
      return;
    }
    WorldRef world = armed.surface.world();
    BlockPos at = armed.block;
    Box column = new Box(at.x() - 1D, at.y() + 1D - STAND_BELOW, at.z() - 1D, at.x() + 2D, at.y() + COLUMN_HEIGHT, at.z() + 2D);
    for (EntityRef entity : world.entitiesIn(column, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (living.isDead() || !living.isValid() || !triggers(owner, living, at)) {
        continue;
      }
      if (store.remove(armed) != null) {
        erupt(owner, armed, living);
      }
      return;
    }
    if (now >= armed.nextPuffTick) {
      armed.nextPuffTick = now + getConfig().puffTicks;
      BlockRef block = world.blockAt(at.x(), at.y(), at.z());
      cue(top(armed), new FxCue(RangedPairCues.SLEEPER_MARK, FxArgs.builder().id("block", block.type()).build()), FxPriority.AMBIENT,
          FxKind.AESTHETIC, null, (FxEmitter emitter) -> emitter.particle(Particles.blockCrack(block.state()), 2, 0.15D, 0.02D, 0.15D, 0.01D, 0.02D));
    }
  }

  private boolean triggers(PlayerRef owner, LivingRef living, BlockPos at) {
    double y = living.location().y();
    if (y < at.y() + 1D - STAND_BELOW || y > at.y() + 1D + STAND_ABOVE || living.uuid().equals(owner.uuid())) {
      return false;
    }
    int bx = living.location().blockX();
    int bz = living.location().blockZ();
    if (living instanceof PlayerRef) {
      return bx == at.x() && bz == at.z() && TargetRules.harmable(this, owner, living);
    }
    return Math.abs(bx - at.x()) <= 1 && Math.abs(bz - at.z()) <= 1 && living.has(EntityTrait.MONSTER)
        && !TargetRules.claimed(living) && TargetRules.harmable(this, owner, living);
  }

  private void erupt(PlayerRef owner, SleeperStore.Armed armed, LivingRef target) {
    int level = getActiveLevel(owner);
    boolean player = target instanceof PlayerRef;
    double damage = armed.damage * (player ? getConfig().playerShare : byLevel(getConfig().bonusByLevel, level));
    if (!player && !near(owner, target)) {
      KillRules.barren(target, owner.uuid(), SOURCE, 0L, true);
    }
    ERUPTING.set(target.uuid());
    try {
      AbilityDamage.deal(target, damage, owner);
    } finally {
      ERUPTING.remove();
    }
    if (!player) {
      RangedSnares.pin(this, target, getConfig().pinAmplifier, (int) byLevel(getConfig().pinTicksByLevel, level));
    }
    Loc feet = target.location();
    BlockRef block = armed.surface.world().blockAt(armed.block.x(), armed.block.y(), armed.block.z());
    cue(feet, new FxCue(RangedPairCues.SLEEPER_ERUPT, FxArgs.builder().id("block", block.type()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(block.state()), 10, 0.3D, 0.1D, 0.3D, 0.2D, 0.1D)
            .sound(Sounds.ENTITY_ARROW_HIT, 0.8F, 0.9F));
    surface(armed, owner);
    addStat(owner, "ranged-excavation.sleeper-shot.eruptions", 1D);
  }

  private static Loc top(SleeperStore.Armed armed) {
    return new Loc(armed.surface.world(), armed.block.x() + 0.5D, armed.block.y() + 1D, armed.block.z() + 0.5D);
  }

  private boolean near(PlayerRef owner, LivingRef target) {
    double range = getConfig().killCreditRange;
    return owner.isOnline() && owner.world().uid().equals(target.world().uid())
        && owner.location().distanceSquared(target.location()) <= range * range;
  }

  private void dropAll(List<SleeperStore.Armed> records, @Nullable PlayerRef known) {
    for (SleeperStore.Armed armed : records) {
      if (store.remove(armed) != null) {
        surface(armed, known);
      }
    }
  }

  /** The arrow comes back up as one ordinary arrow on the surface, with the pickup status it was loosed with. */
  private void surface(SleeperStore.Armed armed, @Nullable PlayerRef known) {
    Loc at = armed.surface;
    PlayerRef owner = known != null ? known : AdaptApi.platform().host().player(armed.owner);
    ProjectileRef arrow = owner == null || armed.snapshot == null ? null : armed.snapshot.spawn(at, Vec3.ZERO, owner, (ProjectileRef copy) -> {
      copy.setPickupRule(armed.pickup);
      RangedProjectiles.markCopy(copy);
    });
    if (arrow == null) {
      at.world().spawn(RangedProjectiles.ARROW, at, (EntityRef spawned) -> {
        if (spawned instanceof ProjectileRef plain) {
          plain.setPickupRule(armed.pickup);
          RangedProjectiles.markCopy(plain);
        }
      });
    }
  }

  /** Most damage an eruption may carry: what a full draw of the launcher in hand deals. */
  private double cap(PlayerRef player) {
    for (ItemRef held : List.of(player.inventory().mainHand(), player.inventory().offHand())) {
      if (held != null && (ArrowShots.BOW.equals(held.type()) || ArrowShots.CROSSBOW.equals(held.type()))) {
        return RangedBows.fullDrawDamage(held);
      }
    }
    return getConfig().fallbackCap;
  }

  @ConfigDescription("Arrows that land in soft ground burrow in and erupt under the next hostile mob to step on or beside them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(List.of("minecraft:arrow"));
    @ConfigDoc(value = "Ticks a buried arrow stays armed at levels 1, 2 and 3.", impact = "Higher values keep a minefield longer.")
    int[] lifeTicksByLevel = {400, 600, 800};
    @ConfigDoc(value = "Arrows armed at once at levels 1, 2 and 3; a new one retires the oldest.", impact = "Higher values lay bigger minefields.")
    int[] armedByLevel = {3, 4, 5};
    @ConfigDoc(value = "Multiplier on the damage the arrow carried at impact, at levels 1, 2 and 3.", impact = "Higher values make eruptions hit harder.")
    double[] bonusByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "Ticks Pinning Shot's slowness holds the mob hit, at levels 1, 2 and 3.", impact = "Higher values hold mobs longer.")
    int[] pinTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Amplifier of the slowness the eruption applies.", impact = "Higher values slow mobs harder.")
    int pinAmplifier = 2;
    @ConfigDoc(value = "Share of the damage a player standing on the exact block takes.", impact = "Higher values hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Blocks from the buried arrow's mob within which the shooter must stand for the kill to pay XP and loot.", impact = "Higher values let you farm from farther away.")
    double killCreditRange = 32D;
    @ConfigDoc(value = "Ticks between the dust puffs a buried arrow gives off.", impact = "Lower values make armed ground easier to spot.")
    long puffTicks = 40L;
    @ConfigDoc(value = "Damage cap used when neither hand holds a bow or crossbow.", impact = "Higher values let handless eruptions hit harder.")
    double fallbackCap = 6D;
  }
}
