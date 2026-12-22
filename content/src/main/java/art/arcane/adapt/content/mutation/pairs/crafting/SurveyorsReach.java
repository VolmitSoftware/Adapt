package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Crafting leading Architect, third ability: while a Chalk Line wand, a Mason's Template, a Prefab Crate or a block for
 * the Builder's Wand is in hand, Architect aims reach 64, 80 or 96 blocks. Only the point-setting rays change; the block
 * interaction range attribute is never touched, so breaking and opening stay at arm's length.
 */
public final class SurveyorsReach extends PairAbility<SurveyorsReach.Config> {
  private static final Id SOURCE = Id.adapt("crafting/surveyors_reach");
  private static final double FACE_OFFSET = 0.51D;

  private static volatile @Nullable SurveyorsReach active;

  public SurveyorsReach(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  protected void onRuntimeActivated() {
    active = this;
    ArchitectReach.contribute(SOURCE, this::reach);
  }

  @Override
  public void unregister() {
    active = null;
    ArchitectReach.withdraw(SOURCE);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  /** The reach this player's Architect aims have now: the configured one with an Architect tool in hand, else none. */
  private double reach(PlayerRef player) {
    int level = getActiveLevel(player);
    return level > 0 && holdsTool(player.inventory().mainHand()) ? byLevel(getConfig().reachByLevel, level) : 0D;
  }

  private static boolean holdsTool(@Nullable ItemRef held) {
    if (held == null || held.isEmpty()) {
      return false;
    }
    MasonsTemplate template = MasonsTemplate.find();
    return ChalkWandItem.read(held) != null || PrefabCrate.Crate.ITEM.is(held)
        || template != null && template.read(held).isPresent() || ArchitectBuilds.placedState(held) != null;
  }

  /**
   * Chalk Line accepted a wand point on {@code face} of {@code clicked}: fires when the block lies past the player's own
   * reach, so only points this ability made possible are marked.
   */
  public static void pointSet(PlayerRef player, BlockRef clicked, BlockFace face) {
    SurveyorsReach ability = active;
    if (ability == null || ability.getActiveLevel(player) <= 0 || !holdsTool(player.inventory().mainHand())) {
      return;
    }
    Vec3 centre = new Vec3(clicked.x() + 0.5D, clicked.y() + 0.5D, clicked.z() + 0.5D);
    double near = player.hasAttribute(Attributes.BLOCK_INTERACTION_RANGE)
        ? player.attributeBase(Attributes.BLOCK_INTERACTION_RANGE)
        : ArchitectReach.VANILLA_REACH;
    if (centre.distance(player.eyeLocation().position()) <= near) {
      return;
    }
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    Loc at = Loc.of(clicked.world(), centre.add(normal.multiply(FACE_OFFSET)));
    ability.fire(player, null, at, false, new Point(at, normal));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Point point = context(Point.class);
    if (point == null) {
      return Outcome.MISSED;
    }
    Vec3 hand = player.eyeLocation().position().subtract(new Vec3(0D, 0.3D, 0D));
    FxCue cue = new FxCue(CraftingPairCues.SURVEYORS_REACH, FxArgs.builder().vector("at", point.at().position())
        .vector("normal", point.normal()).vector("from", hand).build());
    if (!CraftingPairCues.playOwn(this, player, cue, getConfig().cueTicks)) {
      Fx.now(this, point.at(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
          .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), 3, 0, 0, 0, 0.03D, 0D);
      Fx.now(this, player.eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
          .sound(Sounds.BLOCK_STONE_HIT, 0.35F, 1.6F);
    }
    return Outcome.QUIET;
  }

  /** The face point a far wand click set, and that face's outward normal. */
  record Point(Loc at, Vec3 normal) {
  }

  @ConfigDescription("Architect tools set points, fill, stamp and unfold crates from much farther away without raising your block reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks Architect aims reach while an Architect tool is in hand, at levels 1, 2 and 3.", impact = "Higher values mark and place from farther away.")
    double[] reachByLevel = {64D, 80D, 96D};
    @ConfigDoc(value = "Ticks the chalk line to a far point stays drawn.", impact = "Higher values keep the line on screen longer.")
    int cueTicks = 10;
  }
}
