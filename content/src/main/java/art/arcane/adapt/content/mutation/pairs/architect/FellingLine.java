package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Architect leading Axes, first ability: a felling made in the stance Timberfall does not use topples the natural tree
 * along your facing. Its logs do not go to your inventory: they land as a beam of placed logs lying along the fall line,
 * following the ground and spanning gaps and water on its ends, and every creature under the fall takes a crushing blow.
 */
public final class FellingLine extends PairAbility<FellingLine.Config> {
  private static final Id KEY = Id.adapt("architect/felling_line");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WOOD_FALL = Id.minecraft("block.wood.fall");
  private final Map<UUID, Felling> felling = new ConcurrentHashMap<>();

  public FellingLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spruce_log"));
    requires(Timberfall.ID);
    Timberfall.onFell(KEY, this::take);
  }

  @Override
  public void unregister() {
    Timberfall.onFell(KEY, null);
    felling.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beamLengthByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().crushPerLogByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().crushCapByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || VEIN_MINED.get(origin) || Integrations.isFellingBreak(e) || !AxeFelling.isWood(origin.type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || felling.containsKey(player.uuid()) || !toppleStance(player)) {
      return;
    }
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() < 1.0E-6D) {
      return;
    }
    fire(player, null, origin.location(), false, new Swing(e, stump(origin), ArchitectPlain.dominant(look, false)));
  }

  /** The stance Timberfall leaves free: unsneaked while it fells on sneak, and the reverse; sneaking when it takes both. */
  private static boolean toppleStance(PlayerRef player) {
    Timberfall timberfall = owned(Timberfall.ID, Timberfall.class);
    if (timberfall == null) {
      return false;
    }
    AxePreferences.Trigger trigger = timberfall.preference(player, AxePreferences.TRIGGER);
    boolean sneaking = player.isSneaking();
    return trigger == AxePreferences.Trigger.ALWAYS ? sneaking : !trigger.accepts(sneaking);
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Timberfall.Tree tree = Timberfall.tree(player, swing.stump(), getConfig().maxTreeLogs);
    if (tree == null || anyPlaced(tree.logs())) {
      return Outcome.MISSED;
    }
    swing.event().setCancelled(true);
    Felling pending = new Felling(swing.stump(), tree.logType(), swing.stump().state(), swing.direction(), use.level());
    felling.put(player.uuid(), pending);
    if (!AdaptApi.scheduler().runEntity(player, () -> topple(player, pending), 1)) {
      felling.remove(player.uuid());
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Timberfall asks before it drops a felled tree's logs: the tree this ability is toppling keeps them for the beam. */
  private boolean take(PlayerRef player, BlockRef origin, Set<BlockRef> logs) {
    Felling pending = felling.get(player.uuid());
    if (pending == null || !pending.stump().equals(origin)) {
      return false;
    }
    pending.logs().addAll(logs);
    return true;
  }

  /** The tree comes down through Timberfall, leaves to the inventory; the beam lands once the trunk has tipped over. */
  private void topple(PlayerRef player, Felling pending) {
    Timberfall timberfall = owned(Timberfall.ID, Timberfall.class);
    BlockRef stump = pending.stump();
    boolean felled = timberfall != null && player.isOnline()
        && timberfall.fell(player, stump, (List<ItemRef> drops) -> give(player, drops, stump));
    felling.remove(player.uuid());
    int logs = pending.logs().size();
    if (!felled || logs == 0) {
      return;
    }
    int length = Math.min(logs, byLevel(getConfig().beamLengthByLevel, pending.level()));
    cue(stump.location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.FELLING_LINE,
            args(pending, length, false)), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .line(Particles.blockCrack(beamState(pending)), pending.direction().x() * length, 0.05D,
                pending.direction().z() * length, Math.min(16, length * 2))
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.6F, 0.6F));
    if (!AdaptApi.scheduler().runAt(stump.location(), () -> land(player, pending, logs), getConfig().tipTicks)) {
      land(player, pending, logs);
    }
  }

  /** The trunk lands: creatures under the fall line are crushed, then the open cells take the beam's logs. */
  private void land(PlayerRef player, Felling pending, int logs) {
    if (!player.isOnline()) {
      return;
    }
    int length = Math.min(logs, byLevel(getConfig().beamLengthByLevel, pending.level()));
    List<BlockRef> line = line(player, pending.stump(), pending.direction(), length);
    Set<UUID> hit = new HashSet<>();
    for (int i = 0; i < line.size(); i++) {
      for (EntityRef entity : line.get(i).world().entitiesIn(column(line.get(i)), (EntityRef found) -> found instanceof LivingRef)) {
        LivingRef living = (LivingRef) entity;
        if (!living.uuid().equals(player.uuid()) && !living.isDead() && hit.add(living.uuid())) {
          crush(player, living, line.size() - i, pending.level());
        }
      }
    }
    BlockStateRef beam = beamState(pending);
    int laid = 0;
    for (BlockRef cell : line) {
      if (cell.world().entitiesIn(cellBox(cell), (EntityRef found) -> found instanceof LivingRef).isEmpty()) {
        cell.setState(beam, true);
        XpProvenance.recordPlacement(cell, player);
        laid++;
      }
    }
    if (logs > laid) {
      Erasing.giveBack(player, pending.logType(), pending.stump(), logs - laid);
    }
    if (laid > 0) {
      addStat(player, "architect.felling-line.logs-laid", laid);
    }
    cue(pending.stump().location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.FELLING_LINE,
            args(pending, line.size(), true)), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .line(Particles.blockCrack(beam), pending.direction().x() * line.size(), 0.1D,
                pending.direction().z() * line.size(), Math.min(24, line.size() * 2))
            .sound(WOOD_FALL, 1.0F, 0.7F));
  }

  /**
   * The cells the beam lands in, from the cell past the stump along {@code step}: it keeps the stump's height over
   * gaps and water, steps one block up a rise or down a drop that has ground under it, and stops at a wall or a cell the
   * player may not build in. Cells past the last one resting on ground are dropped, so the beam rests on its ends.
   */
  private List<BlockRef> line(PlayerRef player, BlockRef stump, Vec3 step, int length) {
    WorldRef world = stump.world();
    int dx = (int) Math.round(step.x());
    int dz = (int) Math.round(step.z());
    int y = stump.y();
    List<BlockRef> line = new ArrayList<>(length);
    for (int i = 1; i <= length; i++) {
      int x = stump.x() + (dx * i);
      int z = stump.z() + (dz * i);
      BlockRef cell = world.blockAt(x, y, z);
      if (!open(cell)) {
        cell = world.blockAt(x, y + 1, z);
        if (!open(cell) || y + 1 >= world.maxHeight()) {
          break;
        }
        y++;
      } else if (y - 1 > world.minHeight() && open(world.blockAt(x, y - 1, z)) && !world.blockAt(x, y - 1, z).isLiquid()
          && world.blockAt(x, y - 2, z).isSolid()) {
        y--;
        cell = world.blockAt(x, y, z);
      }
      if (!canBlockPlace(player, cell.location())) {
        break;
      }
      line.add(cell);
    }
    while (!line.isEmpty() && !line.getLast().relative(0, -1, 0).isSolid()) {
      line.removeLast();
    }
    return line;
  }

  private void crush(PlayerRef player, LivingRef target, int logsOnIt, int level) {
    if (!TargetRules.harmable(this, player, target)) {
      return;
    }
    double damage = Math.min(byLevel(getConfig().crushCapByLevel, level), byLevel(getConfig().crushPerLogByLevel, level) * logsOnIt);
    if (target instanceof PlayerRef) {
      damage = Math.min(getConfig().playerCap, damage * getConfig().playerShare);
    }
    AbilityDamage.deal(target, damage, player);
    AxesKit.addSunder(player, target, getConfig().sunderStacks);
    target.addEffect(EffectInstance.of(SLOWNESS, getConfig().flatTicks, getConfig().flatAmplifier));
    addStat(player, "architect.felling-line.crushed", 1);
    cue(target.location(), new FxCue(ArchitectDeclarations.Cues.FELLING_LINE, FxArgs.builder().flag("crush", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.POOF, 6, 0.4D));
  }

  private FxArgs args(Felling pending, int length, boolean land) {
    return FxArgs.builder().vector("direction", pending.direction()).integer("length", length)
        .id("block", pending.logType()).flag("land", land).build();
  }

  /** The felled log's own state, turned to lie along the beam. */
  private static BlockStateRef beamState(Felling pending) {
    BlockStateRef state = pending.logState();
    return state.property("axis") == null ? state : state.with("axis", Math.abs(pending.direction().x()) > 0.5D ? "x" : "z");
  }

  private static void give(PlayerRef player, List<ItemRef> drops, BlockRef at) {
    for (ItemRef drop : drops) {
      Erasing.give(player, drop, at);
    }
  }

  /** The lowest log of the unbroken column the struck log stands in. */
  private static BlockRef stump(BlockRef origin) {
    BlockRef stump = origin;
    while (stump.y() > stump.world().minHeight() && stump.relative(0, -1, 0).type().equals(origin.type())) {
      stump = stump.relative(0, -1, 0);
    }
    return stump;
  }

  private static boolean anyPlaced(Set<BlockRef> logs) {
    for (BlockRef log : logs) {
      if (XpProvenance.isPlayerPlaced(log)) {
        return true;
      }
    }
    return false;
  }

  private static boolean open(BlockRef cell) {
    return cell.isAir() || (cell.isReplaceable() && !cell.isLiquid());
  }

  /** The cell and the two above it, where a log coming down along the line strikes. */
  private static Box column(BlockRef cell) {
    return new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 2D, cell.z() + 1D);
  }

  private static Box cellBox(BlockRef cell) {
    return new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
  }

  private record Swing(BlockBreakEvent event, BlockRef stump, Vec3 direction) {
  }

  private record Felling(BlockRef stump, Id logType, BlockStateRef logState, Vec3 direction, int level, Set<BlockRef> logs) {
    Felling(BlockRef stump, Id logType, BlockStateRef logState, Vec3 direction, int level) {
      this(stump, logType, logState, direction, level, ConcurrentHashMap.newKeySet());
    }
  }

  @ConfigDescription("A felling in the stance Timberfall leaves free topples the tree along your facing as a placed log beam that crushes what it lands on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest beam in logs at levels 1, 2 and 3; the rest of the tree goes to your inventory.", impact = "Higher values lay longer bridges and crush farther.")
    int[] beamLengthByLevel = {12, 20, 32};
    @ConfigDoc(value = "Damage per log that lands on a creature, from where it stands to the crown, at levels 1, 2 and 3.", impact = "Higher values make the fall hit harder.")
    double[] crushPerLogByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most crush damage one creature takes at levels 1, 2 and 3.", impact = "Higher values let tall trees hit harder.")
    double[] crushCapByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Share of the crush damage a player takes.", impact = "Higher values make the fall more dangerous in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most crush damage a player takes.", impact = "Higher values make the fall more dangerous in PvP.")
    double playerCap = 8D;
    @ConfigDoc(value = "Sunder stacks a crushed creature gets.", impact = "Higher values strip more armor.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Ticks a crushed creature is knocked flat (Slowness).", impact = "Higher values keep it down longer.")
    int flatTicks = 20;
    @ConfigDoc(value = "Slowness amplifier while knocked flat (3 is Slowness IV).", impact = "Higher values pin it harder.")
    int flatAmplifier = 3;
    @ConfigDoc(value = "Ticks the trunk takes to tip over before it lands.", impact = "Higher values give more time to step out of the fall line.")
    int tipTicks = 10;
    @ConfigDoc(value = "Most logs one toppled tree is scanned for.", impact = "Higher values topple bigger trees whole.")
    int maxTreeLogs = 256;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
