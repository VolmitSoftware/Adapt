package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Pickaxe, third ability: step into a one by two gap you mined yourself in the last half minute,
 * walled in on its sides, and Shadowmeld's veil takes you at once, with no wait, for as long as you stay crouched in it.
 */
public final class HideyHole extends PairAbility<HideyHole.Config> {
  private static final Id CURTAIN = Id.adapt("stealth/hidey_hole");
  private static final int CURTAIN_TICKS = 40;
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

  private final Map<UUID, Map<BlockPos, Long>> mined = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();

  public HideyHole(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holeMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0) {
      return;
    }
    Map<BlockPos, Long> breaks = mined.computeIfAbsent(player.uuid(), (UUID id) -> new LinkedHashMap<>());
    synchronized (breaks) {
      breaks.put(e.block().pos(), System.currentTimeMillis());
      while (breaks.size() > getConfig().maxRemembered) {
        breaks.remove(breaks.keySet().iterator().next());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      cover.release(player);
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextCheck.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextCheck.put(player.uuid(), now + getConfig().checkMillis);
    int level = getActiveLevel(player);
    if (level <= 0 || !inHole(player, level)) {
      cover.release(player);
      return;
    }
    if (cover.holds(player.uuid())) {
      cover.hold(player);
    } else {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    mined.remove(e.player().uuid());
    nextCheck.remove(e.player().uuid());
    cover.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cover.hold(player);
    AnchorPort.current().place(player.location().add(0, 1, 0), new AnchorSpec(CURTAIN, player.uuid().toString(),
        FxCue.of(StealthDeclarations.cue("curtain")), CURTAIN_TICKS, false));
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("curtain")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.09D));
    return Outcome.INSTANT;
  }

  private boolean inHole(PlayerRef player, int level) {
    Map<BlockPos, Long> breaks = mined.get(player.uuid());
    if (breaks == null) {
      return false;
    }
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef head = feet.relative(0, 1, 0);
    long since = System.currentTimeMillis() - byLevel(getConfig().holeMillisByLevel, level);
    synchronized (breaks) {
      Long feetAt = breaks.get(feet.pos());
      Long headAt = breaks.get(head.pos());
      if (feetAt == null || headAt == null || feetAt < since || headAt < since) {
        return false;
      }
    }
    return walled(feet) && walled(head);
  }

  private boolean walled(BlockRef block) {
    int solid = 0;
    for (BlockFace side : SIDES) {
      if (block.relative(side).isSolid()) {
        solid++;
      }
    }
    return solid >= getConfig().wallsNeeded;
  }

  @Override
  public void unregister() {
    mined.clear();
    nextCheck.clear();
    cover.clear();
    super.unregister();
  }

  @ConfigDescription("Crouching in a fresh one by two hole you mined veils you at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How recently the hole must have been mined at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let older holes hide you.")
    long[] holeMillisByLevel = {15_000L, 30_000L, 45_000L};
    @ConfigDoc(value = "Solid sides each of the two hole blocks needs, out of 4.", impact = "Lower values let open trenches count.")
    int wallsNeeded = 3;
    @ConfigDoc(value = "Blocks you mined remembered per player.", impact = "Bounds memory.")
    int maxRemembered = 64;
    @ConfigDoc(value = "Time between two hole checks while you crouch, in milliseconds.", impact = "Lower values hide you sooner but check more.")
    long checkMillis = 250L;

    public Config() {
      cooldownMillisByLevel = new long[]{40_000L, 30_000L, 20_000L};
    }
  }
}
