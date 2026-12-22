package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.ChunkTickets;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One Builder Golem job: a stamp laid by a lead golem and the helpers that joined it, paid from {@link GolemStock}. It
 * holds chunk tickets on the stamp's footprint and the lead golem's chunk while the owner is online in its world.
 */
final class BuilderJob {
  private static final double OUTLINE_VIEW = 96D;
  private static final float OUTLINE_DUST = 0.6F;
  private static final int OUTLINE_POINTS = 6;
  private final BuilderGolem ability;
  private final UUID owner;
  private final GolemHandle lead;
  private final List<GolemHandle> helpers = new ArrayList<>();
  private final MasonsTemplate.Data template;
  private final BlockRef anchor;
  private final List<ArchitectPattern.Placement> placements;
  private final Set<Long> footprint;
  private final Set<Long> held = new LinkedHashSet<>();
  private final List<Integer> deferred = new ArrayList<>();
  private final GolemStock stock;
  private int next;
  private int retry = -1;
  private int placed;
  private int refused;
  private double budget;
  private int age;
  private boolean ended;
  private @Nullable TaskHandle task;
  private FxAttach outline = FxAttach.NONE;

  BuilderJob(BuilderGolem ability, UUID owner, GolemHandle lead, MasonsTemplate.Data template, BlockRef anchor,
             List<ArchitectPattern.Placement> placements) {
    this.ability = ability;
    this.owner = owner;
    this.lead = lead;
    this.template = template;
    this.anchor = anchor;
    this.placements = placements;
    this.footprint = footprint(placements);
    PlayerRef player = AdaptApi.platform().host().player(owner);
    this.stock = new GolemStock(ability, player, lead, anchor, ability.getConfig().depositRadius,
        ability.getConfig().shortTicketTicks);
  }

  /** The chunk keys a stamp covers. */
  static Set<Long> footprint(List<ArchitectPattern.Placement> placements) {
    Set<Long> chunks = new LinkedHashSet<>();
    for (ArchitectPattern.Placement placement : placements) {
      chunks.add(chunk(placement.block().x() >> 4, placement.block().z() >> 4));
    }
    return chunks;
  }

  UUID owner() {
    return owner;
  }

  GolemHandle lead() {
    return lead;
  }

  List<GolemHandle> helpers() {
    return helpers;
  }

  MasonsTemplate.Data template() {
    return template;
  }

  BlockRef anchor() {
    return anchor;
  }

  UUID world() {
    return anchor.world().uid();
  }

  int next() {
    return next;
  }

  int placed() {
    return placed;
  }

  int refused() {
    return refused;
  }

  GolemStock stock() {
    return stock;
  }

  void restore(int savedNext, int savedPlaced) {
    next = Math.max(0, Math.min(placements.size(), savedNext));
    placed = Math.max(0, savedPlaced);
  }

  /** Takes the tickets and starts the work loop on the lead golem; nothing happens while it already runs. */
  void resume(PlayerRef player) {
    MobRef body = lead.entity();
    if (ended || task != null || body == null || !body.isValid() || !player.world().uid().equals(world())) {
      return;
    }
    holdTickets(body);
    task = AdaptApi.scheduler().repeatEntity(body, this::tick, 1L, 1L, this::retired);
    if (task == null) {
      releaseTickets();
      return;
    }
    showOutline(player);
  }

  /** Lets every ticket go and stops the loop; the job stays known so it can resume. */
  void pause() {
    if (task != null) {
      task.cancel();
      task = null;
    }
    outline.end();
    outline = FxAttach.NONE;
    releaseTickets();
    if (!ended) {
      ability.save(this);
    }
  }

  private void retired() {
    task = null;
    if (!Golems.awake(lead)) {
      finish(null);
    } else {
      pause();
    }
  }

  private void tick() {
    if (ended) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline() || !player.world().uid().equals(world())) {
      pause();
      return;
    }
    int level = ability.level(player);
    if (level <= 0 || !Golems.awake(lead)) {
      finish(player);
      return;
    }
    helpers.removeIf((GolemHandle h) -> !Golems.awake(h) || !h.entity().world().uid().equals(world()));
    followLead(lead.entity());
    age++;
    if (!outline.active() && age % Math.max(1, ability.getConfig().outlineTicks) == 0) {
      dustOutline(player);
    }
    budget = Math.min(budget + ((ability.perSecond(level) * (1 + helpers.size())) / 20D),
        Math.max(1D, ability.getConfig().maxBlocksPerTick));
    if (BuildBatches.isRunning(player) || budget < 1D) {
      return;
    }
    int room = Math.min((int) budget, ability.maxBlocks(level) - placed);
    if (room <= 0) {
      finish(player);
      return;
    }
    List<ArchitectPattern.Placement> batch = collect(player, room);
    if (batch.isEmpty()) {
      if (next >= placements.size() && (retry >= deferred.size())) {
        finish(player);
      }
      return;
    }
    budget -= batch.size();
    lay(player, batch);
  }

  /** The next open, allowed and payable placements; unpaid ones wait for one more pass at the end. */
  private List<ArchitectPattern.Placement> collect(PlayerRef player, int room) {
    List<ArchitectPattern.Placement> batch = new ArrayList<>(room);
    double reach = ability.getConfig().golemReach * ability.getConfig().golemReach;
    while (batch.size() < room) {
      int index = nextIndex();
      if (index < 0) {
        break;
      }
      ArchitectPattern.Placement placement = placements.get(index);
      BlockRef block = placement.block();
      Id item = placement.state().placementItem();
      if (item == null || !open(block)) {
        continue;
      }
      if (nearestWorker(block, reach) == null) {
        GolemWorkMotion.walkTo(lead, block, ability.getConfig().golemReach);
        stepBack(index);
        break;
      }
      if (!ability.canBlockPlace(player, block.location())) {
        refused++;
        continue;
      }
      GolemStock.Lack lack = stock.lack(AdaptApi.platform().host().items().create(item));
      if (lack != GolemStock.Lack.NONE) {
        if (retry >= 0) {
          stock.miss(item, lack);
        } else {
          deferred.add(index);
        }
        continue;
      }
      batch.add(placement);
    }
    return batch;
  }

  private int nextIndex() {
    if (next < placements.size()) {
      return next++;
    }
    if (retry < 0) {
      retry = 0;
    }
    return retry < deferred.size() ? deferred.get(retry++) : -1;
  }

  private void stepBack(int index) {
    if (retry > 0 && deferred.get(retry - 1) == index) {
      retry--;
    } else if (next > 0 && next - 1 == index) {
      next--;
    }
  }

  private void lay(PlayerRef player, List<ArchitectPattern.Placement> batch) {
    Map<Long, ArchitectPattern.Placement> byBlock = new HashMap<>();
    BuildBatch.Builder build = BuildBatch.of(ability, player).limit(batch.size()).pace(batch.size()).payFrom(stock);
    for (ArchitectPattern.Placement placement : batch) {
      build.place(placement.block(), placement.state());
      byBlock.put(key(placement.block()), placement);
    }
    build.onDone((BuildResult result) -> {
      List<ArchitectPattern.Placement> partners = new ArrayList<>();
      for (BlockRef block : result.blocks()) {
        ArchitectPattern.Placement placement = byBlock.get(key(block));
        if (placement == null) {
          continue;
        }
        placed++;
        XpProvenance.recordPlacement(block, player);
        settled(player, block, placement.state());
        ArchitectPattern.Placement partner = ArchitectPattern.partner(placement);
        if (partner != null && open(partner.block())) {
          partners.add(partner);
        }
      }
      if (!partners.isEmpty()) {
        BuildBatch.Builder halves = BuildBatch.of(ability, player).free().pace(partners.size())
            .payFrom(GolemStock.PAIRED_HALF);
        for (ArchitectPattern.Placement partner : partners) {
          halves.place(partner.block(), partner.state());
        }
        BuildBatches.startAfter(player, halves.build());
      }
      if (placed % 64 == 0) {
        ability.save(this);
      }
    });
    if (!BuildBatches.start(build.build())) {
      return;
    }
    ArchitectPattern.Placement first = batch.getFirst();
    GolemHandle worker = nearestWorker(first.block(), Double.MAX_VALUE);
    MobRef body = (worker == null ? lead : worker).entity();
    body.lookAt(first.block().center());
    body.swingHand(Hand.MAIN_HAND);
    int upcoming = Math.min(next, placements.size() - 1);
    Id carried = upcoming >= 0 ? placements.get(upcoming).state().placementItem() : null;
    if (carried != null) {
      LayerPort.current().show(body, LayerSpec.of(GolemancyDeclarations.LAYER_CARRIED)
          .item(AdaptApi.platform().host().items().create(carried)).forTicks(20));
    }
  }

  /** A puff of the block's own dust and its vanilla place sound where it went down. */
  private void settled(PlayerRef player, BlockRef block, BlockStateRef state) {
    Id sound = placeSound(state);
    Fx.cue(ability, block.center(), new FxCue(GolemancyDeclarations.CUE_BUILDER_GOLEM, FxArgs.builder()
            .id("block", state.type()).id("sound", sound).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        fx -> fx.burst(Particles.blockCrack(state), 4, 0.3D).sound(sound, 0.7F, 0.9F));
  }

  static Id placeSound(BlockStateRef state) {
    Id broken = state.breakSound();
    if (broken == null) {
      return Id.minecraft("block.stone.place");
    }
    String path = broken.path();
    return path.endsWith(".break") ? Id.of(broken.namespace(), path.substring(0, path.length() - 5) + "place") : broken;
  }

  private void showOutline(PlayerRef player) {
    outline.end();
    int[] box = bounds();
    outline = Fx.attachOwn(ability, player, new FxCue(GolemancyDeclarations.CUE_BUILDER_GOLEM, FxArgs.builder()
        .flag("outline", true).vector("min", new Vec3(box[0], box[1], box[2]))
        .vector("max", new Vec3(box[3] + 1D, box[4] + 1D, box[5] + 1D)).build()), FxKind.AESTHETIC);
    if (!outline.active()) {
      dustOutline(player);
    }
  }

  /** The stamp's twelve edges in faint chalk dust for the owner alone. */
  private void dustOutline(PlayerRef player) {
    int[] box = bounds();
    Vec3 low = new Vec3(box[0], box[1], box[2]);
    Vec3 high = new Vec3(box[3] + 1D, box[4] + 1D, box[5] + 1D);
    Loc near = new Loc(anchor.world(), low.x(), low.y(), low.z());
    if (!player.location().sameWorld(near) || player.location().distanceSquared(near) > OUTLINE_VIEW * OUTLINE_VIEW) {
      return;
    }
    ParticleSpec chalk = Particles.dust(SkillMaterial.ARCHITECT_CHALK, OUTLINE_DUST);
    for (int corner = 0; corner < 8; corner++) {
      Vec3 from = corner(low, high, corner);
      for (int axis = 0; axis < 3; axis++) {
        if ((corner & (1 << axis)) != 0) {
          continue;
        }
        Vec3 to = corner(low, high, corner | (1 << axis));
        Fx.now(ability, new Loc(anchor.world(), from.x(), from.y(), from.z()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
            .only(player).line(chalk, to.x(), to.y(), to.z(), OUTLINE_POINTS);
      }
    }
  }

  private static Vec3 corner(Vec3 low, Vec3 high, int bits) {
    return new Vec3((bits & 1) == 0 ? low.x() : high.x(), (bits & 2) == 0 ? low.y() : high.y(),
        (bits & 4) == 0 ? low.z() : high.z());
  }

  private int[] bounds() {
    int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    for (ArchitectPattern.Placement placement : placements) {
      BlockRef block = placement.block();
      box[0] = Math.min(box[0], block.x());
      box[1] = Math.min(box[1], block.y());
      box[2] = Math.min(box[2], block.z());
      box[3] = Math.max(box[3], block.x());
      box[4] = Math.max(box[4], block.y());
      box[5] = Math.max(box[5], block.z());
    }
    return placements.isEmpty() ? new int[]{anchor.x(), anchor.y(), anchor.z(), anchor.x(), anchor.y(), anchor.z()} : box;
  }

  private @Nullable GolemHandle nearestWorker(BlockRef block, double reach) {
    GolemHandle best = null;
    double bestDistance = reach;
    List<GolemHandle> crew = new ArrayList<>(helpers);
    crew.add(lead);
    for (GolemHandle golem : crew) {
      Loc at = golem.entity().location();
      double distance = at.sameWorld(block.location()) ? at.distanceSquared(block.center()) : Double.MAX_VALUE;
      if (distance <= bestDistance) {
        best = golem;
        bestDistance = distance;
      }
    }
    return best;
  }

  private boolean open(BlockRef block) {
    WorldRef world = block.world();
    return block.y() >= world.minHeight() && block.y() < world.maxHeight()
        && world.isChunkLoaded(block.x() >> 4, block.z() >> 4) && (block.isAir() || block.isReplaceable());
  }

  /** Keeps the lead golem's own chunk ticketed as it walks. */
  private void followLead(MobRef body) {
    long here = chunk(body.location().blockX() >> 4, body.location().blockZ() >> 4);
    if (held.contains(here)) {
      return;
    }
    WorldRef world = anchor.world();
    if (ChunkTickets.hold(world, (int) here, (int) (here >> 32), this)) {
      held.add(here);
    }
    for (Long chunk : List.copyOf(held)) {
      if (chunk != here && !footprint.contains(chunk)) {
        ChunkTickets.release(world, (int) (long) chunk, (int) (chunk >> 32), this, false);
        held.remove(chunk);
      }
    }
  }

  private void holdTickets(MobRef body) {
    WorldRef world = anchor.world();
    Set<Long> wanted = new LinkedHashSet<>(footprint);
    wanted.add(chunk(body.location().blockX() >> 4, body.location().blockZ() >> 4));
    for (Long chunk : wanted) {
      if (!held.contains(chunk) && ChunkTickets.hold(world, (int) (long) chunk, (int) (chunk >> 32), this)) {
        held.add(chunk);
      }
    }
  }

  private void releaseTickets() {
    WorldRef world = anchor.world();
    for (Long chunk : held) {
      ChunkTickets.release(world, (int) (long) chunk, (int) (chunk >> 32), this, false);
    }
    held.clear();
  }

  void finish(@Nullable PlayerRef player) {
    if (ended) {
      return;
    }
    ended = true;
    pause();
    ability.ended(this, player);
  }

  private static long chunk(int chunkX, int chunkZ) {
    return (chunkX & 0xFFFFFFFFL) | ((long) chunkZ << 32);
  }

  private static long key(BlockRef block) {
    return ((long) block.x() & 0x3FFFFFFL) | (((long) block.z() & 0x3FFFFFFL) << 26) | (((long) block.y() & 0xFFFL) << 52);
  }
}
