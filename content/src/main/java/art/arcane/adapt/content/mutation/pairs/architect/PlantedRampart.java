package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.ShieldReflect;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Blocking, first ability: Living Wall's plant raises a rampart of the first placeable block stack
 * in the hotbar instead of tinted glass, along a finished chalk guide when one runs within reach. Mob shots that hit it
 * fly back at their shooter; a player's shot flies back only where that player may be hurt, at a share of its damage.
 * A sneak-punch, a new plant or its timer folds it back into the inventory. Blocks still out are owed in the player
 * file, so a crash or logout returns them on the next join.
 */
public final class PlantedRampart extends PairAbility<PlantedRampart.Config> {
  private static final Id KEY = Id.adapt("architect/planted_rampart");
  private static final int HOTBAR = 9;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "planted_rampart");
  private final MutationStore.PlayerSlot<List<String>> owed = MutationStore.player(this, "owed", DataCodecs.STRING_LIST, 512);
  private final Map<UUID, Rampart> ramparts = playerState();
  private final Map<UUID, Sent> sent = new ConcurrentHashMap<>();

  public PlantedRampart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
    requires(LivingWall.ID);
  }

  private record Plant(Loc origin, Vec3 facing, int slot) {
  }

  private record Rampart(TemporaryTerrain.Lease lease, Id type, BlockStateRef state, boolean pays, Vec3 facing) {
  }

  private record Sent(UUID owner, long until) {
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    LivingWall.onPlant(KEY, this::planted);
  }

  @Override
  public void unregister() {
    LivingWall.onPlant(KEY, null);
    for (UUID owner : List.copyOf(ramparts.keySet())) {
      fold(owner, null);
    }
    sent.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " x " + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().playerReflectShare, 0) + ", " + Format.f(getConfig().playerReflectCap, 0), 3);
  }

  private boolean planted(PlayerRef player, Loc origin, Vec3 facing, int level) {
    int slot = getActiveLevel(player) > 0 ? blockSlot(player) : -1;
    return slot >= 0 && fire(player, null, origin, false, new Plant(origin, facing, slot));
  }

  @Override
  public Outcome run(BlockUse use) {
    Plant plant = context(Plant.class);
    PlayerRef player = use.player();
    if (plant == null) {
      return Outcome.MISSED;
    }
    fold(player.uuid(), null);
    ItemRef stack = player.inventory().item(plant.slot());
    BlockStateRef state = ArchitectBuilds.placedState(stack);
    if (state == null || !ArchitectPlacement.placeable(stack)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level);
    List<BlockRef> cells = RampartShape.guided(player, owned(ArchitectChalkLine.ID, ArchitectChalkLine.class), width, height,
        getConfig().guideRange);
    if (cells.isEmpty()) {
      cells = RampartShape.straight(plant.origin(), plant.facing(), width, height);
    }
    boolean pays = player.gameMode().isSurvivalLike();
    if (pays && cells.size() > stack.amount()) {
      cells = cells.subList(0, stack.amount());
    }
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    Id type = state.placementItem();
    UUID owner = player.uuid();
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, getConfig().playerGap, true, true,
        (BlockRef broken) -> returned(owner, type, broken, pays ? 1 : 0));
    int lifeTicks = ticks(byLevel(getConfig().lastsMillisByLevel, level));
    TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks + getConfig().leaseGraceTicks, rules);
    if (lease == null || lease.cells().isEmpty()) {
      if (lease != null) {
        lease.release();
      }
      return Outcome.MISSED;
    }
    List<BlockRef> standing = lease.cells();
    if (pays) {
      int kept = stack.amount() - standing.size();
      player.inventory().setItem(plant.slot(), kept > 0 ? stack.copyWithAmount(kept) : AdaptApi.platform().host().items().empty());
      adjust(player, type, standing.size());
    }
    Rampart rampart = new Rampart(lease, type, state, pays, plant.facing());
    ramparts.put(owner, rampart);
    AdaptApi.scheduler().runAt(standing.get(0).location(), () -> fold(owner, rampart), lifeTicks);
    addStat(player, "architect.planted-rampart.raised", standing.size());
    Id placeSound = FreeClimb.materialSound(standing.get(0), "place");
    cue(base(standing), new FxCue(ArchitectDeclarations.Cues.PLANTED_RAMPART, args(type, standing, false, placeSound)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(state), standing.size() * 2, 0.8D)
            .sound(placeSound, 0.9F, 0.9F));
    return Outcome.QUIET;
  }

  private FxArgs args(Id type, List<BlockRef> cells, boolean fold, Id sound) {
    BlockRef first = cells.get(0);
    BlockRef last = cells.get(cells.size() - 1);
    int low = Integer.MAX_VALUE;
    int high = Integer.MIN_VALUE;
    for (BlockRef cell : cells) {
      low = Math.min(low, cell.y());
      high = Math.max(high, cell.y());
    }
    return FxArgs.builder().id("block", type)
        .vector("from", new Vec3(first.x() + 0.5D, low, first.z() + 0.5D))
        .vector("to", new Vec3(last.x() + 0.5D, low, last.z() + 0.5D))
        .integer("height", high - low + 1).flag("fold", fold).id("sound", sound).build();
  }

  /** The first placeable full block stack in the hand, then the hotbar; -1 when none. */
  static int blockSlot(PlayerRef player) {
    int held = player.inventory().heldSlot();
    if (held >= 0 && held < HOTBAR && placeable(player.inventory().item(held))) {
      return held;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (placeable(player.inventory().item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  private static boolean placeable(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && ArchitectBuilds.placedState(item) != null && ArchitectPlacement.placeable(item);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef clicked = e.clickedBlock();
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || clicked == null || !player.isSneaking()) {
      return;
    }
    Rampart rampart = ramparts.get(player.uuid());
    if (rampart != null && holds(rampart, clicked)) {
      e.setCancelled(true);
      fold(player.uuid(), rampart);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BlockRef block = e.hitBlock();
    ProjectileRef projectile = e.projectile();
    if (ramparts.isEmpty() || block == null || projectile == null || BlockingMirror.reflected(projectile)
        || !(projectile.shooter() instanceof LivingRef shooter) || !shooter.isValid()) {
      return;
    }
    for (Map.Entry<UUID, Rampart> entry : ramparts.entrySet()) {
      if (holds(entry.getValue(), block)) {
        PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
        if (owner != null && owner.isOnline() && !shooter.uuid().equals(owner.uuid())) {
          reflect(e, owner, shooter, block);
        }
        return;
      }
    }
  }

  /** A mob's shot flies back at it; a player's only where the owner may hurt that player, else it stops at the wall. */
  private void reflect(ProjectileHitEvent e, PlayerRef owner, LivingRef shooter, BlockRef block) {
    boolean player = shooter instanceof PlayerRef;
    if (!canDamageTarget(owner, shooter) || (!player && TargetRules.isAlly(owner, shooter))) {
      return;
    }
    ProjectileRef projectile = e.projectile();
    Vec3 back = shooter.location().add(0D, shooter.height() * 0.6D, 0D).position().subtract(projectile.location().position());
    if (back.lengthSquared() < 1.0E-4D) {
      return;
    }
    double speed = Math.max(getConfig().minReflectSpeed, Math.sqrt(projectile.velocity().lengthSquared()));
    Vec3 out = e.hitFace() == null ? back.normalize() : new Vec3(e.hitFace().dx(), e.hitFace().dy(), e.hitFace().dz());
    Loc from = projectile.location().add(out.multiply(getConfig().reflectClearance));
    ProjectileRef copy = ShieldReflect.launchUnowned(projectile, from, back.normalize().multiply(speed));
    if (copy == null) {
      return;
    }
    e.setCancelled(true);
    if (player) {
      long now = System.currentTimeMillis();
      sent.values().removeIf((Sent old) -> old.until() < now);
      sent.put(copy.uuid(), new Sent(owner.uuid(), now + getConfig().reflectTrackMillis));
    }
    addStat(owner, "architect.planted-rampart.shots-returned", 1);
    Loc face = block.center().add(out.multiply(0.51D));
    cue(face, new FxCue(ArchitectDeclarations.Cues.PLANTED_RAMPART, FxArgs.builder().flag("reflect", true).vector("normal", out).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fallback) -> fallback
            .burst(Particles.END_ROD, 4, 0.2D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.3F));
  }

  /** A returned shot hitting a player deals its share, capped, and nothing where the rampart's owner may not hurt them. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (sent.isEmpty() || !(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    Sent record = sent.remove(shot.uuid());
    if (record == null || !(e.entity() instanceof PlayerRef victim)) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(record.owner());
    if (owner == null || !canDamageTarget(owner, victim)) {
      e.setCancelled(true);
      return;
    }
    e.setDamage(Math.min(getConfig().playerReflectCap, e.damage() * getConfig().playerReflectShare));
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    if (terrain.live(player) == 0 && owed.get(player) != null) {
      for (Map.Entry<Id, Integer> debt : Debts.read(owed.get(player)).entrySet()) {
        Erasing.giveBack(player, debt.getKey(), player.world().blockAt(player.location()), debt.getValue());
      }
      owed.clear(player);
    }
  }

  /** Folds the owner's rampart (only {@code expected} when given): the standing pieces go back into the inventory. */
  private void fold(UUID owner, @Nullable Rampart expected) {
    Rampart rampart = expected == null ? ramparts.remove(owner) : (ramparts.remove(owner, expected) ? expected : null);
    if (rampart == null || !rampart.lease().live()) {
      return;
    }
    List<BlockRef> standing = rampart.lease().cells();
    rampart.lease().release();
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (standing.isEmpty() || player == null || !player.isOnline()) {
      return;
    }
    Id breakSound = rampart.state().breakSound();
    cue(base(standing), new FxCue(ArchitectDeclarations.Cues.PLANTED_RAMPART, args(rampart.type(), standing, true, breakSound)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(rampart.state()), standing.size() * 2, 0.8D)
            .sound(breakSound, 0.7F, 1.0F));
    if (rampart.pays()) {
      returned(owner, rampart.type(), standing.get(0), standing.size());
    }
  }

  private void returned(UUID owner, Id type, BlockRef at, int count) {
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (count <= 0 || player == null || !player.isOnline()) {
      return;
    }
    Erasing.giveBack(player, type, at, count);
    adjust(player, type, -count);
  }

  private void adjust(PlayerRef player, Id type, int change) {
    owed.set(player, Debts.adjust(owed.get(player), type, change));
  }

  private static boolean holds(Rampart rampart, BlockRef block) {
    for (BlockRef cell : rampart.lease().cells()) {
      if (cell.x() == block.x() && cell.y() == block.y() && cell.z() == block.z()
          && cell.world().uid().equals(block.world().uid())) {
        return true;
      }
    }
    return false;
  }

  /** The middle of the rampart's bottom row. */
  private static Loc base(List<BlockRef> cells) {
    double x = 0D;
    double z = 0D;
    double y = Double.MAX_VALUE;
    for (BlockRef cell : cells) {
      x += cell.x() + 0.5D;
      z += cell.z() + 0.5D;
      y = Math.min(y, cell.y());
    }
    return new Loc(cells.get(0).world(), x / cells.size(), y, z / cells.size());
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("Living Wall plants a rampart of the block in your hotbar instead of glass, along your chalk guide, sending mob shots back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rampart width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Rampart height in blocks at levels 1, 2 and 3.", impact = "Higher values stop jumping and taller mobs.")
    int[] heightByLevel = {3, 3, 4};
    @ConfigDoc(value = "How long the rampart stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold the position longer.")
    long[] lastsMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Farthest a chalk guide may run from you for the rampart to follow it, in blocks.", impact = "Higher values follow guides drawn farther away.")
    double guideRange = 8D;
    @ConfigDoc(value = "Share of its damage a player's shot keeps when the rampart sends it back.", impact = "Higher values punish archers more.")
    double playerReflectShare = 0.5D;
    @ConfigDoc(value = "Most damage a sent back shot deals a player.", impact = "Higher values punish archers more.")
    double playerReflectCap = 6D;
    @ConfigDoc(value = "Least speed a sent back shot flies at, in blocks per tick.", impact = "Higher values send slow shots back harder.")
    double minReflectSpeed = 1.2D;
    @ConfigDoc(value = "How far off the face a sent back shot starts, in blocks.", impact = "Rarely needs changing.")
    double reflectClearance = 0.3D;
    @ConfigDoc(value = "How long a shot sent back at a player keeps its damage rule, in milliseconds.", impact = "Rarely needs changing.")
    long reflectTrackMillis = 10_000L;
    @ConfigDoc(value = "Cells within this many blocks of another player stay open.", impact = "Higher values keep the rampart farther from other players.")
    int playerGap = 1;
    @ConfigDoc(value = "Ticks the blocks stay held past the fold, so the fold always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 20;
  }
}
