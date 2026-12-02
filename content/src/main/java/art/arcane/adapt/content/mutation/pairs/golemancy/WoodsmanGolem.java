package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemFirstChopEvent;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Golemancy leading Axes, first ability: Lumber golems fell the whole tree at once, as Wood-Miner does. From level 2
 * they clear the crown as Leaf-Miner does, and at level 3 they throw their axe at hostile mobs near them between jobs.
 */
public final class WoodsmanGolem extends PairAbility<WoodsmanGolem.Config> {
  private static final Id CHOP = Id.minecraft("generic");
  private final Map<UUID, Long> nextThrow = playerState();

  public WoodsmanGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().logsByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> throwAxes(player, now));
      }
    }
  }

  /** At the throw level, each working Lumber golem hits the nearest hostile near it. */
  void throwAxes(PlayerRef owner, long now) {
    int level = getActiveLevel(owner);
    if (level < getConfig().throwLevel || now < nextThrow.getOrDefault(owner.uuid(), 0L)) {
      return;
    }
    nextThrow.put(owner.uuid(), now + getConfig().throwMillis);
    for (GolemHandle golem : Golems.near(owner, getConfig().reach, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.LUMBER))) {
      MobRef body = golem.entity();
      LivingRef foe = foe(owner, body);
      if (foe != null) {
        AdaptApi.scheduler().runEntity(foe, () -> foe.damage(getConfig().throwDamage, CHOP, body));
        Vec3 path = foe.location().position().subtract(body.location().position());
        cue(body.location().add(0, 1.2D, 0), new FxCue(GolemancyDeclarations.CUE_AXE_THROW, FxArgs.builder().vector("span", path)
                .build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fx) -> {
              if (fx.viewerCount() > 0) {
                GolemRigs.beam(this, body.location().add(0, 1.2D, 0), path, Golems.SHOT_GLASS, 0.05D, 6, FxKind.AESTHETIC,
                    owner, DisplayRig::fallbackViewer);
              }
            });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemFirstChopEvent e) {
    if (getActiveLevel(e.owner()) > 0) {
      BlockRef stump = GolemWork.target(e.golem(), e.task());
      if (stump != null) {
        fire(e.owner(), null, stump.center(), false, e.golem());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    WorldRef world = golem == null ? null : golem.entity().world();
    if (world == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    ItemRef axe = GolemWork.chestTool(golem, ItemKinds::isAxe);
    List<BlockRef> logs = connected(world, use.center().blockX(), use.center().blockY(), use.center().blockZ(),
        byLevel(getConfig().logsByLevel, use.level()), true);
    List<BlockRef> crown = use.level() >= getConfig().leafLevel && !logs.isEmpty()
        ? connected(world, logs.getLast().x(), logs.getLast().y(), logs.getLast().z(), getConfig().maxLeaves, false) : List.of();
    if (axe != null && !logs.isEmpty()) {
      Loc hand = golem.entity().location().add(0D, golem.entity().height() * 0.7D, 0D);
      Vec3 toward = logs.getLast().center().position().subtract(hand.position());
      ThrownPort.current().throwItem(golem.entity(), axe.copyWithAmount(1), hand, toward.multiply(0.12D),
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_AXE).gravity(0D).returns(ThrownSpec.Return.AFTER_TICKS, 10).build());
    }
    List<BlockRef> ordered = new ArrayList<>(crown);
    ordered.addAll(logs.reversed());
    if (GolemWork.breakWave(this, owner, ordered, (BlockRef block) -> GolemWork.breakFor(this, owner, block,
        logs.contains(block) ? axe : null), (List<ItemRef> felled) -> GolemWork.deliver(golem, felled))) {
      return Outcome.INSTANT;
    }
    List<ItemRef> haul = new ArrayList<>();
    for (BlockRef block : logs) {
      haul.addAll(GolemWork.breakFor(this, owner, block, axe));
    }
    for (BlockRef block : crown) {
      haul.addAll(GolemWork.breakFor(this, owner, block, null));
    }
    if (haul.isEmpty()) {
      return Outcome.MISSED;
    }
    GolemWork.deliver(golem, haul);
    return Outcome.INSTANT;
  }

  /** Logs, or leaves, connected to the given block, at most {@code limit}, searched outward. */
  private static List<BlockRef> connected(WorldRef world, int x, int y, int z, int limit, boolean logs) {
    List<BlockRef> found = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockPos> open = new ArrayDeque<>();
    BlockPos start = new BlockPos(x, y, z);
    seen.add(start);
    open.add(start);
    while (!open.isEmpty() && found.size() < limit && seen.size() < limit * 27) {
      BlockPos at = open.poll();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = logs ? 0 : -1; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockPos next = new BlockPos(at.x() + dx, at.y() + dy, at.z() + dz);
            if (found.size() >= limit || !seen.add(next)) {
              continue;
            }
            Id type = world.blockAt(next).type();
            if (logs ? ItemKinds.isLog(type) : ItemKinds.isLeaves(type)) {
              found.add(world.blockAt(next));
              open.add(next);
            }
          }
        }
      }
    }
    return found;
  }

  private LivingRef foe(PlayerRef owner, MobRef golem) {
    double r = getConfig().throwRange;
    for (EntityRef near : golem.nearbyEntities(r, r, r)) {
      if (near instanceof LivingRef mob && !(near instanceof PlayerRef) && !mob.isDead() && mob.has(EntityTrait.MONSTER)
          && Golems.of(mob).isEmpty() && canPVE(owner, mob)) {
        return mob;
      }
    }
    return null;
  }

  @ConfigDescription("Lumber golems fell whole trees, clear the crown from level 2 and throw axes at hostiles at level 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most logs felled after each chop at levels 1, 2 and 3.", impact = "Higher values fell bigger trees at once.")
    int[] logsByLevel = {16, 32, 64};
    @ConfigDoc(value = "Level from which the crown's leaves are cleared too.", impact = "Lower values clear leaves sooner.")
    int leafLevel = 2;
    @ConfigDoc(value = "Most leaves cleared after each felling.", impact = "Higher values clear bigger crowns.")
    int maxLeaves = 64;
    @ConfigDoc(value = "Level from which Lumber golems throw their axe at hostiles.", impact = "Lower values arm golems sooner.")
    int throwLevel = 3;
    @ConfigDoc(value = "Time between two axe throws of your golems, in milliseconds.", impact = "Lower values throw more often.")
    long throwMillis = 4_000L;
    @ConfigDoc(value = "Damage of a thrown axe.", impact = "Higher values hit harder.")
    double throwDamage = 6D;
    @ConfigDoc(value = "Blocks from a golem it throws at.", impact = "Higher values reach farther hostiles.")
    double throwRange = 10D;
    @ConfigDoc(value = "Blocks from you within which Lumber golems throw.", impact = "Higher values cover farther work areas.")
    double reach = 96D;
  }
}
