package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Blocking, second ability: Living Wall's planted shield, with a pickaxe on the hotbar and an opening in
 * natural rock ahead, closes the opening cell for cell with the rock around it and hands the shield straight back. The
 * owner mines one plug block for a firing slit; a few more open the whole plug.
 */
public final class QuarriedWall extends PairAbility<QuarriedWall.Config> {
  private static final Id DEEPSLATE_PLACE = Id.minecraft("block.deepslate.place");
  private static final Id EQUIP = Id.minecraft("item.armor.equip_generic");
  private final Map<UUID, RockOpening.Closure> pending = playerState();
  private final Map<UUID, Integer> slits = playerState();
  private Subscription shaper = Subscription.NONE;
  private Subscription walls = Subscription.NONE;

  public QuarriedWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_bricks"));
    requires(LivingWall.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    shaper.cancel();
    walls.cancel();
    shaper = LivingWall.shapePlant(this::shape);
    walls = LivingWall.onWall(new Standing());
  }

  @Override
  public void unregister() {
    shaper.cancel();
    walls.cancel();
    shaper = Subscription.NONE;
    walls = Subscription.NONE;
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " by " + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50D, 0), 2);
  }

  /** Reads the opening ahead and answers Living Wall's plant with its cells, or null for the straight glass wall. */
  private @Nullable LivingWall.Plan shape(PlayerRef player, int level) {
    pending.remove(player.uuid());
    if (getActiveLevel(player) <= 0 || !pickaxeOnHotbar(player)) {
      return null;
    }
    Plant plant = new Plant();
    fire(player, null, player.location(), false, plant);
    if (plant.closure == null) {
      return null;
    }
    pending.put(player.uuid(), plant.closure);
    return new LivingWall.Plan(plant.closure.cells(), plant.closure.materials(),
        byLevel(getConfig().durationTicksByLevel, getActiveLevel(player)), true);
  }

  /** Carries the opening out of {@link #run}. */
  private static final class Plant {
    private RockOpening.Closure closure;
  }

  @Override
  public Outcome run(BlockUse use) {
    Plant plant = context(Plant.class);
    if (plant == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    plant.closure = RockOpening.read(use.player(), getConfig().reach, byLevel(getConfig().widthByLevel, level),
        byLevel(getConfig().heightByLevel, level), byLevel(getConfig().maxCellsByLevel, level));
    return plant.closure == null ? Outcome.MISSED : Outcome.QUIET;
  }

  private static boolean pickaxeOnHotbar(PlayerRef player) {
    for (int slot = 0; slot < 9; slot++) {
      if (ItemKinds.isPickaxe(player.inventory().item(slot))) {
        return true;
      }
    }
    return false;
  }

  /** The owner mining a plug block opens only that cell; the third one opens the rest. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    LivingWall wall = owned(LivingWall.ID, LivingWall.class);
    if (wall == null || e.protectionProbe() || !slits.containsKey(player.uuid()) || !wall.openCell(player.uuid(), e.block())) {
      return;
    }
    int opened = slits.merge(player.uuid(), 1, Integer::sum);
    if (opened >= getConfig().cellsToEnd) {
      LivingWall.Span span = wall.span(player.uuid());
      if (span != null) {
        for (BlockRef cell : span.blocks()) {
          wall.openCell(player.uuid(), cell);
        }
      }
    }
  }

  /** Marks the owner's plug as standing once Living Wall raised it, and draws the closing. */
  private final class Standing implements LivingWall.WallListener {
    @Override
    public void planted(PlayerRef owner, List<BlockRef> raised) {
      RockOpening.Closure closure = pending.remove(owner.uuid());
      if (closure == null || raised.isEmpty()) {
        return;
      }
      slits.put(owner.uuid(), 0);
      show(owner, closure, raised.size());
    }

    @Override
    public void lifted(PlayerRef owner, boolean pickedUp) {
      slits.remove(owner.uuid());
    }
  }

  private void show(PlayerRef player, RockOpening.Closure opening, int cells) {
    Map<Id, Integer> counts = new HashMap<>();
    for (Id rock : opening.materials().values()) {
      counts.merge(rock, 1, Integer::sum);
    }
    Id rock = counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Id.minecraft("stone"));
    Vec3 center = opening.center().add(0D, opening.height() * 0.5D, 0D);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(rock);
    Vec3 around = center.subtract(player.location().position());
    cue(player.location().add(0D, 1D, 0D), new FxCue(PickaxesDeclarations.CUE_QUARRIED_WALL, FxArgs.builder().id("block", rock)
            .vector("center", center).vector("direction", opening.facing()).integer("width", opening.width())
            .integer("height", opening.height()).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(state), Math.min(24, 4 + cells), around.x(), around.y() - 1D, around.z(),
            opening.width() * 0.3D, opening.height() * 0.25D).sound(DEEPSLATE_PLACE, 0.8F, 0.8F).sound(EQUIP, 0.6F, 1.1F));
  }

  @ConfigDescription("Living Wall, with a pickaxe on the hotbar, closes the opening in natural rock ahead with that rock and returns the shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks ahead of you within which the opening is read.", impact = "Higher values seal openings farther away.")
    int reach = 3;
    @ConfigDoc(value = "Widest opening sealed at levels 1, 2 and 3.", impact = "Higher values seal wider caves.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Tallest opening sealed at levels 1, 2 and 3.", impact = "Higher values seal taller caves.")
    int[] heightByLevel = {3, 4, 5};
    @ConfigDoc(value = "Most cells one plug fills at levels 1, 2 and 3.", impact = "Higher values seal larger openings.")
    int[] maxCellsByLevel = {15, 28, 45};
    @ConfigDoc(value = "Ticks the plug stands at levels 1, 2 and 3.", impact = "Higher values keep the opening shut longer.")
    int[] durationTicksByLevel = {600, 1200, 2400};
    @ConfigDoc(value = "Plug blocks you mine before the whole plug opens; fewer than this only cut firing slits.", impact = "Lower values end the plug sooner.")
    int cellsToEnd = 3;
  }
}
