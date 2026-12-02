package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Set;

/**
 * Pickaxes leading Discovery, first ability: a Quarry Sense scan also outlines geodes, then mineshafts and dungeons,
 * then other buried structures, within part of its radius.
 */
public final class SeamSurvey extends PairAbility<SeamSurvey.Config> {
  private static final Set<Id> GEODE = Set.of(Id.minecraft("budding_amethyst"));
  private static final Set<Id> DUNGEON = Set.of(Id.minecraft("spawner"));
  private static final Id MINESHAFT = Id.minecraft("mineshaft");
  private static final Id MINESHAFT_MESA = Id.minecraft("mineshaft_mesa");
  private static final Id OUTLINE = Id.minecraft("light_blue_stained_glass");
  private static final Rgb PURPLE = new Rgb(170, 90, 230);
  private static final Rgb GREY = new Rgb(150, 150, 150);
  private static final Rgb BLUE = new Rgb(80, 170, 255);

  private Subscription key = Subscription.NONE;

  public SeamSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().radiusShareByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.QUARRY_SENSE, (PlayerRef player) -> pressed(player));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.QUARRY_SENSE) || getActiveLevel(player) <= 0 || !PickaxeSignals.quarryScan(e)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  private void pressed(PlayerRef player) {
    if (player.isOnline() && getActiveLevel(player) > 0 && PickaxeSignals.quarryKey(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    int radius = Math.max(4, (int) Math.round(getConfig().scanRadius * byLevel(getConfig().radiusShareByLevel, level)));
    int ticks = getConfig().glowTicks;
    boolean dungeons = level >= getConfig().mineshaftLevel;
    PickaxeSignals.reveal(this, player, radius, getConfig().maxMarks,
        (Id type) -> GEODE.contains(type) || (dungeons && DUNGEON.contains(type)), ticks,
        (Id type) -> GEODE.contains(type) ? PURPLE : GREY);
    outlineStructures(player, radius, level, ticks);
    return Outcome.INSTANT;
  }

  private void outlineStructures(PlayerRef player, int radius, int level, int ticks) {
    if (level < getConfig().mineshaftLevel) {
      return;
    }
    BlockStateRef outline = AdaptApi.platform().host().items().blockState(OUTLINE);
    if (outline == null) {
      return;
    }
    Loc at = player.location();
    WorldRef world = player.world();
    int chunks = (radius >> 4) + 1;
    int shown = 0;
    for (int cx = at.chunkX() - chunks; cx <= at.chunkX() + chunks; cx++) {
      for (int cz = at.chunkZ() - chunks; cz <= at.chunkZ() + chunks; cz++) {
        if (!world.isChunkLoaded(cx, cz)) {
          continue;
        }
        for (GeneratedStructure structure : world.structuresAt(cx, cz)) {
          boolean mineshaft = MINESHAFT.equals(structure.type()) || MINESHAFT_MESA.equals(structure.type())
              || MINESHAFT.equals(structure.structure()) || MINESHAFT_MESA.equals(structure.structure());
          if (shown >= getConfig().maxMarks || (!mineshaft && level < getConfig().structuresLevel)) {
            continue;
          }
          Box box = structure.bounds();
          ViewerDisplayPort.current().showCuboid(getId().toString(), "structure-" + structure.structure() + "-" + cx + ":" + cz,
              player, new Loc(world, box.minX(), box.minY(), box.minZ()),
              new Vec3(box.widthX(), box.height(), box.widthZ()), outline, BLUE, false, ticks);
          shown++;
        }
      }
    }
  }

  @ConfigDescription("A Quarry Sense scan also outlines geodes, mineshafts, dungeons and buried structures nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the survey radius searched at levels 1, 2 and 3.", impact = "Higher values find structures farther away.")
    double[] radiusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full survey radius in blocks before the level share.", impact = "Higher values search farther but read more blocks.")
    int scanRadius = 24;
    @ConfigDoc(value = "Level from which mineshafts and dungeons are outlined.", impact = "Lower values show them sooner.")
    int mineshaftLevel = 2;
    @ConfigDoc(value = "Level from which every other structure is outlined.", impact = "Lower values show them sooner.")
    int structuresLevel = 3;
    @ConfigDoc(value = "Most outlines of each kind per scan.", impact = "Higher values show more at once.")
    int maxMarks = 8;
    @ConfigDoc(value = "Ticks the outlines last.", impact = "Higher values keep them shown longer.")
    int glowTicks = 200;
  }
}
