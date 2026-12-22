package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hunter leading Architect, second ability: sneak and swap hands near your prey and a tinted glass ring rises round
 * you. Walking mobs cannot cross it, your Apex Predator ramp on mobs inside does not fade, and each hit on them adds a
 * stack. Players break its glass in one hit; it leaves a gap round bosses and creatures someone has a claim on.
 */
public final class KillingPen extends PairAbility<KillingPen.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "hunter-killing-pen");
  private final Map<UUID, Pen> pens = playerState();
  private Subscription stepBonus = Subscription.NONE;

  public KillingPen(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
    requires(ApexPredator.ID, MasterBuilder.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    stepBonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    stepBonus.cancel();
    for (Pen pen : List.copyOf(pens.values())) {
      pen.close();
    }
    pens.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(c.ticksByLevel, level) * 50L, 0), 2);
    statLore(v, c.extraStacks, 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** Sneak and swap with a weapon or tool near prey raises the pen; the swap only stays cancelled when it does. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || !armed(player.inventory().mainHand())
        || !readyToFire(player)) {
      return;
    }
    LivingRef prey = prey(player);
    if (prey != null && fire(player, prey, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  /** Pen glass gives way to any player's first hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    if (terrain.owns(e.block())) {
      e.setInstaBreak(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    Pen old = pens.remove(player.uuid());
    if (old != null) {
      old.close();
    }
    Loc center = player.location();
    int radius = byLevel(c.radiusByLevel, use.level());
    int ticks = byLevel(c.ticksByLevel, use.level());
    List<BlockRef> cells = plan(player, center, radius);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Pen pen = new Pen(center, radius, AdaptApi.clock().millis() + (ticks * 50L));
    int batch = Math.max(1, c.buildBlocksPerTick);
    int batches = (cells.size() + batch - 1) / batch;
    lay(player, pen, cells.subList(0, Math.min(batch, cells.size())), ticks);
    if (pen.leases.isEmpty() && batches <= 1) {
      return Outcome.MISSED;
    }
    for (int index = 1; index < batches; index++) {
      List<BlockRef> part = cells.subList(index * batch, Math.min(cells.size(), (index + 1) * batch));
      int delay = index;
      AdaptApi.scheduler().runAt(center, () -> {
        if (pens.get(player.uuid()) == pen) {
          lay(player, pen, part, ticks - delay);
        }
      }, delay);
    }
    pens.put(player.uuid(), pen);
    pen.task = AdaptApi.scheduler().repeatAt(center, () -> watch(player, pen), 0L, c.holdRefreshTicks);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, pen, batches, false);
    addStat(player, "hunter.killing-pen.pens", 1);
    return Outcome.QUIET;
  }

  /**
   * The ring's cells, bottom row first: the Master Builder ring fill round the player, each column set on the ground
   * near their feet, minus cells by a boss or a claimed creature and spots the player may not build on.
   */
  private List<BlockRef> plan(PlayerRef player, Loc center, int radius) {
    Config c = getConfig();
    WorldRef world = center.world();
    ChalkWandItem.Point middle = new ChalkWandItem.Point(center.blockX(), center.blockY(), center.blockZ());
    ChalkWandItem.Plan plan = new ChalkWandItem.Plan(world.uid(),
        List.of(middle, new ChalkWandItem.Point(middle.x() + radius, middle.y(), middle.z())), ChalkWandItem.Plane.XZ);
    List<Loc> open = gaps(player, center, radius);
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < c.height; up++) {
      rows.add(new ArrayList<>());
    }
    for (ChalkWandItem.Point column : ArchitectChalkFill.fill(ChalkWandItem.Mode.CIRCLE, plan,
        ArchitectChalkFill.Shape.OUTLINE, 1, 1, radius)) {
      int ground = ground(world, column.x(), center.blockY(), column.z());
      if (ground == Integer.MIN_VALUE) {
        continue;
      }
      for (int up = 0; up < c.height && ground + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(column.x(), ground + up, column.z());
        if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && !near(open, cell)
            && canBlockPlace(player, cell.location())) {
          rows.get(up).add(cell);
        }
      }
    }
    List<BlockRef> cells = new ArrayList<>();
    rows.forEach(cells::addAll);
    return cells;
  }

  /** Where bosses, golems and creatures claimed by anyone stand; the ring stays open beside them so they walk out. */
  private List<Loc> gaps(PlayerRef player, Loc center, int radius) {
    double reach = radius + getConfig().gap + 1D;
    Box area = new Box(center.x() - reach, center.y() - getConfig().snapDown - 1D, center.z() - reach,
        center.x() + reach, center.y() + getConfig().height + getConfig().snapUp + 1D, center.z() + reach);
    List<Loc> open = new ArrayList<>();
    for (EntityRef entity : center.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (!living.uuid().equals(player.uuid())
          && (TargetRules.isBoss(living) || TargetRules.claimed(living) || living.has(EntityTrait.GOLEM))) {
        open.add(living.location());
      }
    }
    return open;
  }

  private boolean near(List<Loc> open, BlockRef cell) {
    int gap = getConfig().gap;
    for (Loc at : open) {
      if (Math.abs(at.blockX() - cell.x()) <= gap && Math.abs(at.blockZ() - cell.z()) <= gap
          && cell.y() >= at.blockY() - gap && cell.y() <= at.blockY() + 1 + gap) {
        return true;
      }
    }
    return false;
  }

  /** The first open cell standing on a solid block from a little above {@code y} down; MIN_VALUE when none. */
  private int ground(WorldRef world, int x, int y, int z) {
    for (int at = y + getConfig().snapUp; at >= y - getConfig().snapDown; at--) {
      if (at - 1 < world.minHeight() || at >= world.maxHeight()) {
        continue;
      }
      BlockRef cell = world.blockAt(x, at, z);
      if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  private void lay(PlayerRef player, Pen pen, List<BlockRef> cells, int ticks) {
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      changes.add(new TemporaryTerrain.BlockChange(cell, glass));
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, getConfig().gap, true, true, null);
    TemporaryTerrain.Lease lease = terrain.place(player, changes, Math.max(1, ticks), rules);
    if (lease != null) {
      pen.leases.add(lease);
    }
  }

  /** While the pen stands, the ramp on every mob inside holds; when it falls, the pen is let go. */
  private void watch(PlayerRef player, Pen pen) {
    long now = AdaptApi.clock().millis();
    if (pens.get(player.uuid()) != pen || now >= pen.until || !player.isValid() || !pen.standing()) {
      pens.remove(player.uuid(), pen);
      pen.close();
      return;
    }
    long holdUntil = System.currentTimeMillis() + (getConfig().holdRefreshTicks * 50L) + getConfig().holdMarginMillis;
    for (EntityRef entity : pen.center.world().entitiesIn(pen.area(getConfig().height),
        (EntityRef found) -> found instanceof LivingRef && !(found instanceof PlayerRef))) {
      if (pen.inside(entity)) {
        HunterRamp.holdDecay(player, entity.uuid(), holdUntil);
      }
    }
    cue(player, pen, 1, true);
  }

  /** One extra Apex Predator stack for a hit on a mob inside the player's standing pen; players never. */
  int extraStacks(PlayerRef player, EntityRef target) {
    if (target instanceof PlayerRef) {
      return 0;
    }
    Pen pen = pens.get(player.uuid());
    return pen != null && AdaptApi.clock().millis() < pen.until && pen.inside(target) ? getConfig().extraStacks : 0;
  }

  private static boolean armed(@Nullable ItemRef hand) {
    return hand != null && (ItemKinds.isTool(hand) || ItemKinds.isRanged(hand));
  }

  /** A creature on the player's Apex Predator ramp or blood trail within reach, nearest first; null when none. */
  private @Nullable LivingRef prey(PlayerRef player) {
    double reach = getConfig().preyReach;
    Loc at = player.location();
    Box area = new Box(at.x() - reach, at.y() - reach, at.z() - reach, at.x() + reach, at.y() + reach, at.z() + reach);
    ApexPredator apex = HunterKit.apex(player);
    long now = System.currentTimeMillis();
    LivingRef best = null;
    double nearest = reach * reach;
    for (EntityRef entity : at.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef
        && !(found instanceof PlayerRef))) {
      double distance = entity.location().distanceSquared(at);
      boolean ramped = apex != null && apex.ramps.stacks(player.uuid(), entity.uuid(), apex.getDecayMillis(), now) > 0;
      if (distance <= nearest && (ramped || HunterKit.trailed(player, entity))) {
        best = (LivingRef) entity;
        nearest = distance;
      }
    }
    return best;
  }

  private void cue(PlayerRef player, Pen pen, int buildTicks, boolean hold) {
    Loc floor = pen.center;
    FxArgs args = FxArgs.builder().number("radius", pen.radius).integer("height", getConfig().height)
        .integer("build", buildTicks).flag("hold", hold).build();
    cue(floor, new FxCue(HunterPairCues.KILLING_PEN, args), hold ? FxPriority.AMBIENT : FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          if (hold) {
            emitter.ring(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), pen.radius - 0.7D, 6, 1.2D);
            return;
          }
          emitter.ring(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.8F), pen.radius, 24, 0.1D)
              .sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 0.9F)
              .sound(Sounds.BLOCK_BELL_RESONATE, 0.4F, 1.1F);
        });
  }

  /** One standing pen: where it rose, how far, until when, and the leases that hold its glass. */
  private static final class Pen {
    private final Loc center;
    private final int radius;
    private final long until;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile @Nullable TaskHandle task;

    private Pen(Loc center, int radius, long until) {
      this.center = center;
      this.radius = radius;
      this.until = until;
    }

    private boolean standing() {
      for (TemporaryTerrain.Lease lease : leases) {
        if (lease.live()) {
          return true;
        }
      }
      return leases.isEmpty();
    }

    private boolean inside(EntityRef entity) {
      Loc at = entity.location();
      if (!at.sameWorld(center)) {
        return false;
      }
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return (dx * dx) + (dz * dz) < (double) radius * radius && Math.abs(at.y() - center.y()) <= radius;
    }

    private Box area(int height) {
      return new Box(center.x() - radius, center.y() - radius, center.z() - radius, center.x() + radius,
          center.y() + height + radius, center.z() + radius);
    }

    private void close() {
      TaskHandle running = task;
      task = null;
      if (running != null) {
        running.cancel();
      }
      for (TemporaryTerrain.Lease lease : leases) {
        lease.release();
      }
    }
  }

  @ConfigDescription("Sneak and swap hands near your prey to raise a tinted glass ring that holds your Apex Predator ramp on what is inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ring radius at levels 1, 2 and 3, in blocks.", impact = "Higher values pen a wider arena.")
    int[] radiusByLevel = {4, 5, 6};
    @ConfigDoc(value = "Ring height in blocks.", impact = "Higher values stop more shots from outside.")
    int height = 3;
    @ConfigDoc(value = "How long the ring stands at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the arena longer.")
    int[] ticksByLevel = {200, 240, 300};
    @ConfigDoc(value = "Extra Apex Predator stacks each hit on a mob inside the ring adds.", impact = "Higher values ramp faster inside.")
    int extraStacks = 1;
    @ConfigDoc(value = "How near prey on your ramp or blood trail must be to raise the ring, in blocks.", impact = "Higher values raise it from further off.")
    double preyReach = 8D;
    @ConfigDoc(value = "Blocks of ring left open round bosses, claimed creatures and other players.", impact = "Higher values leave wider gaps.")
    int gap = 1;
    @ConfigDoc(value = "Most ring blocks placed in one tick.", impact = "Lower values spread the build over more ticks.")
    int buildBlocksPerTick = 64;
    @ConfigDoc(value = "Blocks above your feet a ring column may stand.", impact = "Higher values follow rising ground further.")
    int snapUp = 2;
    @ConfigDoc(value = "Blocks below your feet a ring column may stand.", impact = "Higher values follow falling ground further.")
    int snapDown = 4;
    @ConfigDoc(value = "Ticks between refreshes of the ramp hold on mobs inside.", impact = "Lower values follow mobs that walk in sooner.")
    int holdRefreshTicks = 10;
    @ConfigDoc(value = "Milliseconds the ramp hold outlasts each refresh.", impact = "Higher values keep the hold through a late refresh.")
    long holdMarginMillis = 1_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
