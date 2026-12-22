package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Excavation, third ability: where each Earth Mover wave stops, a temporary berm of the soil it ran
 * over rises across its path. Mobs the wave threw that slam into the berm soon after take impact damage and are slowed.
 * The berm holds a while, then crumbles back to what stood there; broken pieces drop nothing.
 */
public final class BermWave extends PairAbility<BermWave.Config> {
  private static final Id KEY = Id.adapt("architect/berm_wave");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id DIRT = Id.minecraft("dirt");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "berm_wave");
  private final Map<UUID, Berm> berms = playerState();
  private final Set<BlockRef> crumbs = ConcurrentHashMap.newKeySet();

  public BermWave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    ExcavationEarthMover.onWaveEnd(KEY, this::waveEnded);
  }

  @Override
  public void unregister() {
    for (Berm berm : List.copyOf(berms.values())) {
      berm.stop();
    }
    berms.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, byLevel(getConfig().heightByLevel, level), 2);
    statLore(v, Format.duration(byLevel(getConfig().standMillisByLevel, level), 0), 3);
    statLore(v, Format.f(byLevel(getConfig().impactDamageByLevel, level), 0), 4);
  }

  /** Berm soil was never dug: a broken berm block drops nothing and pays nothing. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    if (terrain.owns(block)) {
      e.setDropItems(false);
      e.setExperience(0);
      crumbs.add(block);
      AdaptApi.scheduler().runAt(block.location(), () -> crumbs.remove(block), 1);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    if (crumbs.remove(e.block())) {
      for (ItemEntityRef item : List.copyOf(e.items())) {
        item.remove();
      }
      e.items().clear();
    }
  }

  private void waveEnded(ExcavationEarthMover.Wave wave) {
    PlayerRef player = wave.owner();
    if (getActiveLevel(player) > 0) {
      fire(player, null, wave.end(), false, wave);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ExcavationEarthMover.Wave wave = context(ExcavationEarthMover.Wave.class);
    PlayerRef player = use.player();
    if (wave == null) {
      return Outcome.MISSED;
    }
    Berm old = berms.remove(player.uuid());
    if (old != null) {
      old.stop();
    }
    int level = use.level();
    Vec3 along = ArchitectPlain.dominant(new Vec3(wave.direction().x(), 0D, wave.direction().z()), false);
    Vec3 across = new Vec3(-along.z(), 0D, along.x());
    Id soil = soil(wave.soil());
    BlockStateRef state = AdaptApi.platform().host().items().blockState(soil);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    for (BlockRef cell : cells(player, wave.end(), across, byLevel(getConfig().widthByLevel, level),
        byLevel(getConfig().heightByLevel, level))) {
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    int standTicks = (int) (byLevel(getConfig().standMillisByLevel, level) / 50L);
    TemporaryTerrain.Lease lease = changes.isEmpty() ? null : terrain.place(player, changes, standTicks,
        new TemporaryTerrain.Rules(false, true, getConfig().playerGap, true, true, null));
    if (lease == null || lease.cells().isEmpty()) {
      return Outcome.MISSED;
    }
    Berm berm = new Berm(player.uuid(), lease, List.copyOf(wave.hits()), new HashSet<>(), level, new int[1], new TaskHandle[1]);
    berms.put(player.uuid(), berm);
    berm.task()[0] = AdaptApi.scheduler().repeatAt(wave.end(), () -> check(player, berm), 1, 1);
    AdaptApi.scheduler().runAt(wave.end(), () -> crumble(player, berm, soil), standTicks);
    addStat(player, "architect.berm-wave.raised", 1);
    Loc at = wave.end().world().blockAt(wave.end()).center();
    cue(at, new FxCue(ArchitectDeclarations.Cues.BERM_WAVE, args(soil, along, level)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(state), 16, 1.2D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 1F, 0.6F));
    return Outcome.QUIET;
  }

  private FxArgs args(Id soil, Vec3 along, int level) {
    return FxArgs.builder().id("block", soil).vector("along", along)
        .integer("width", byLevel(getConfig().widthByLevel, level))
        .integer("height", byLevel(getConfig().heightByLevel, level)).build();
  }

  /**
   * The berm's cells: {@code width} columns across the wave's end, each {@code height} high from the ground there,
   * leaving open every cell within the player gap of the owner; other players are kept clear by the terrain rules.
   */
  private List<BlockRef> cells(PlayerRef player, Loc end, Vec3 across, int width, int height) {
    WorldRef world = end.world();
    List<BlockRef> cells = new ArrayList<>();
    int half = width / 2;
    double gap = getConfig().playerGap + 0.5D;
    for (int i = -half; i <= width - 1 - half; i++) {
      int x = end.blockX() + (int) Math.round(across.x() * i);
      int z = end.blockZ() + (int) Math.round(across.z() * i);
      int y = ground(world, x, end.blockY(), z);
      if (y == Integer.MIN_VALUE) {
        continue;
      }
      for (int up = 0; up < height && y + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(x, y + up, z);
        if (cell.center().distanceSquared(player.location()) > gap * gap) {
          cells.add(cell);
        }
      }
    }
    return cells;
  }

  /** The lowest open cell standing on solid ground near {@code y} in the column, or MIN_VALUE when none is near. */
  private int ground(WorldRef world, int x, int y, int z) {
    int reach = getConfig().groundReach;
    for (int dy = 0; dy <= reach; dy++) {
      for (int sign : new int[]{1, -1}) {
        int at = y + (dy * sign);
        if (at <= world.minHeight() || at >= world.maxHeight()) {
          continue;
        }
        BlockRef block = world.blockAt(x, at, z);
        if ((block.isAir() || block.isReplaceable()) && !block.isLiquid() && world.blockAt(x, at - 1, z).isSolid()) {
          return at;
        }
      }
    }
    return Integer.MIN_VALUE;
  }

  /** The soil the berm is built from: the commonest shovel block the wave crossed, else dirt. */
  private static Id soil(List<Id> crossed) {
    Map<Id, Integer> counts = new HashMap<>();
    Id best = DIRT;
    int most = 0;
    for (Id type : crossed) {
      if (!ExcavationBlocks.isShovelable(type)) {
        continue;
      }
      int count = counts.merge(type, 1, Integer::sum);
      if (count > most) {
        most = count;
        best = type;
      }
    }
    return best;
  }

  /** Each tick of the impact window: a thrown mob whose body comes within reach of the berm slams into it once. */
  private void check(PlayerRef player, Berm berm) {
    int age = ++berm.clock()[0];
    if (age > getConfig().impactWindowTicks || !berm.lease().live() || !player.isOnline()) {
      berm.task()[0].cancel();
      return;
    }
    for (LivingRef mob : berm.hits()) {
      if (berm.struck().contains(mob.uuid()) || mob.isDead() || !mob.isValid() || mob instanceof PlayerRef
          || !touches(mob.boundingBox().expand(getConfig().impactReach), berm.lease().cells())
          || Mutations.farmed(player, mob) || !TargetRules.harmable(this, player, mob)) {
        continue;
      }
      berm.struck().add(mob.uuid());
      AbilityDamage.deal(mob, byLevel(getConfig().impactDamageByLevel, berm.level()), player);
      mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
      addStat(player, "architect.berm-wave.impacts", 1);
      cue(FxAnchors.contact(mob, mob.location()), new FxCue(ArchitectDeclarations.Cues.BERM_WAVE,
              FxArgs.builder().flag("slam", true).id("block", DIRT).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
              .burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(DIRT)), 8, 0.4D)
              .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.7F));
    }
  }

  private void crumble(PlayerRef player, Berm berm, Id soil) {
    if (!berms.remove(player.uuid(), berm)) {
      return;
    }
    berm.stop();
    if (!berm.lease().cells().isEmpty()) {
      BlockRef first = berm.lease().cells().getFirst();
      cue(first.center(), new FxCue(ArchitectDeclarations.Cues.BERM_WAVE, FxArgs.builder().flag("crumble", true)
              .id("block", soil).integer("cells", berm.lease().cells().size()).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.6F, 0.8F));
    }
  }

  private static boolean touches(Box body, List<BlockRef> cells) {
    for (BlockRef cell : cells) {
      if (body.overlaps(new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D))) {
        return true;
      }
    }
    return false;
  }

  /** One standing berm: its lease, the mobs its wave threw, those already slammed, and its impact clock. */
  private record Berm(UUID owner, TemporaryTerrain.Lease lease, List<LivingRef> hits, Set<UUID> struck, int level,
                      int[] clock, TaskHandle[] task) {
    void stop() {
      if (task[0] != null) {
        task[0].cancel();
      }
      lease.release();
    }
  }

  @ConfigDescription("Each Earth Mover wave raises a temporary berm of earth where it stops; mobs thrown into it are hurt and slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Berm width across the wave at levels 1, 2 and 3, in blocks.", impact = "Higher values wall off wider fronts.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Berm height at levels 1, 2 and 3, in blocks.", impact = "Higher values make a berm mobs cannot jump.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long a berm stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold the line longer.")
    long[] standMillisByLevel = {8_000L, 10_000L, 12_000L};
    @ConfigDoc(value = "Damage a thrown mob takes slamming into the berm at levels 1, 2 and 3.", impact = "Higher values hurt more.")
    double[] impactDamageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Ticks after the wave in which a thrown mob can slam into the berm.", impact = "Higher values count later slams.")
    int impactWindowTicks = 10;
    @ConfigDoc(value = "How near a thrown mob's body must come to a berm block to slam into it, in blocks.", impact = "Higher values count near misses.")
    double impactReach = 0.6D;
    @ConfigDoc(value = "Ticks of Slowness a slammed mob gets.", impact = "Higher values hold mobs at the berm longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier a slammed mob gets; 2 is Slowness III.", impact = "Higher values slow harder.")
    int slowAmplifier = 2;
    @ConfigDoc(value = "Berm cells within this many blocks of a player stay open.", impact = "Higher values leave wider gaps round players.")
    int playerGap = 2;
    @ConfigDoc(value = "Blocks up or down from the wave's end searched for ground to raise each column on.", impact = "Higher values follow steeper slopes.")
    int groundReach = 3;
  }
}
