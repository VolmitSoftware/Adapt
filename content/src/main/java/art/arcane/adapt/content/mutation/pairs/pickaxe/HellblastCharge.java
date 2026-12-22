package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Pickaxes leading Nether, second ability: a Prospector's Charge set on nether stone blows a wider sphere, leaves
 * ancient debris standing and outlines it for its owner alone, with a shorter fuse at each level and, at level 3,
 * a press that works while swimming in lava with Hellwalker.
 */
public final class HellblastCharge extends PairAbility<HellblastCharge.Config> {
  static final Set<Id> OPENS = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"), Id.minecraft("polished_basalt"),
      Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"), Id.minecraft("nether_gold_ore"),
      Id.minecraft("nether_quartz_ore"));
  static final Id DEBRIS = Id.minecraft("ancient_debris");
  private static final Rgb DEEP_RED = SkillMaterial.TRAGOUL_BLOOD;
  private static final Id EXPLODE = Sounds.ENTITY_GENERIC_EXPLODE;

  private Subscription opening = Subscription.NONE;
  private Subscription planning = Subscription.NONE;
  private Subscription pressing = Subscription.NONE;
  private Subscription detonated = Subscription.NONE;

  public HellblastCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
    requires(PickaxeSignals.EARTHSHAKER);
  }

  @Override
  protected void onRuntimeActivated() {
    cancelHooks();
    opening = ProspectorsCharge.addOpenable((PlayerRef player, Id type) -> OPENS.contains(type) && working(player));
    planning = ProspectorsCharge.shapePlan(this::plan);
    pressing = ProspectorsCharge.shapePress(new ProspectorsCharge.PressShaper() {
      @Override
      public int fuseTicks(PlayerRef player, BlockRef wall, int fuseTicks) {
        return working(player) && OPENS.contains(wall.type())
            ? byLevel(getConfig().fuseTicksByLevel, getActiveLevel(player)) : fuseTicks;
      }

      @Override
      public boolean pressInLava(PlayerRef player) {
        return working(player) && getActiveLevel(player) >= getConfig().lavaSetLevel && works(Hellwalker.ID, player);
      }
    });
    detonated = ProspectorsCharge.onDetonated(this::on);
  }

  @Override
  public void unregister() {
    cancelHooks();
    super.unregister();
  }

  private void cancelHooks() {
    opening.cancel();
    planning.cancel();
    pressing.cancel();
    detonated.cancel();
    opening = Subscription.NONE;
    planning = Subscription.NONE;
    pressing = Subscription.NONE;
    detonated = Subscription.NONE;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fuseTicksByLevel, level) * 50L, 0), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private boolean working(PlayerRef player) {
    return getActiveLevel(player) > 0 && requirementsMet(player);
  }

  /** The wider sphere of a charge set on nether stone, ancient debris left out; null for any other charge. */
  private @Nullable List<BlockRef> plan(PlayerRef player, BlockRef center, @Nullable BlockFace pressed, int radius,
                                        int level, ItemRef pickaxe, @Nullable ItemRef charge) {
    if (!working(player) || !OPENS.contains(center.type())) {
      return null;
    }
    int reach = radius + getConfig().extraRadius;
    List<BlockRef> sphere = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dy = -reach; dy <= reach; dy++) {
        for (int dz = -reach; dz <= reach; dz++) {
          if ((dx * dx) + (dy * dy) + (dz * dz) > reach * reach) {
            continue;
          }
          BlockRef block = center.relative(dx, dy, dz);
          if (OPENS.contains(block.type())) {
            sphere.add(block);
          }
        }
      }
    }
    return sphere;
  }

  private void on(ProspectorsCharge.Detonation detonation) {
    PlayerRef player = detonation.player();
    if (working(player) && OPENS.contains(detonation.center().type())) {
      fire(player, null, detonation.center().center(), false, detonation);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProspectorsCharge.Detonation detonation = context(ProspectorsCharge.Detonation.class);
    if (detonation == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    BlockRef center = detonation.center();
    int reach = detonation.radius() + c.extraRadius;
    int shown = outline(player, center, reach + c.outlineMargin);
    cue(center.center(), new FxCue(PickaxesDeclarations.CUE_HELLBLAST_CHARGE, FxArgs.builder().number("radius", reach)
            .integer("debris", shown).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.SOUL_FIRE_FLAME, 16, 0D, 0D, 0D, reach * 0.4D, 0.05D)
            .particle(Particles.FLAME, 8, 0D, 0D, 0D, reach * 0.3D, 0.05D)
            .sound(EXPLODE, c.blastVolume, 0.8F));
    return Outcome.QUIET;
  }

  /** Outlines every ancient debris within {@code reach} of the blast for its owner alone; returns how many. */
  private int outline(PlayerRef player, BlockRef center, int reach) {
    Config c = getConfig();
    int shown = 0;
    for (int dx = -reach; dx <= reach && shown < c.maxOutlines; dx++) {
      for (int dy = -reach; dy <= reach && shown < c.maxOutlines; dy++) {
        for (int dz = -reach; dz <= reach && shown < c.maxOutlines; dz++) {
          BlockRef block = center.relative(dx, dy, dz);
          Loc at = block.location();
          if (DEBRIS.equals(block.type()) && AdaptApi.scheduler().owns(at)
              && PickaxeQuarrySense.showOre(this, player, at, DEBRIS, DEEP_RED, c.outlineTicks)) {
            shown++;
          }
        }
      }
    }
    return shown;
  }

  @ConfigDescription("Prospector's Charges set on nether stone blow a wider hole, leave ancient debris standing and outline it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the blast sphere is wider than a plain charge's.", impact = "Higher values open a bigger hole in nether stone.")
    int extraRadius = 2;
    @ConfigDoc(value = "Fuse of a charge on nether stone at levels 1, 2 and 3, in ticks.", impact = "Lower values blow the charge sooner.")
    int[] fuseTicksByLevel = {60, 40, 20};
    @ConfigDoc(value = "Ticks the ancient debris outline stays.", impact = "Higher values keep the debris marked longer.")
    int outlineTicks = 400;
    @ConfigDoc(value = "Blocks past the blast sphere in which ancient debris is outlined.", impact = "Higher values mark debris farther from the hole.")
    int outlineMargin = 3;
    @ConfigDoc(value = "Most ancient debris one blast outlines.", impact = "Higher values mark more debris per blast.")
    int maxOutlines = 64;
    @ConfigDoc(value = "Lowest level at which a charge can be set while swimming in lava, with Hellwalker.", impact = "Lower values allow it sooner.")
    int lavaSetLevel = 3;
    @ConfigDoc(value = "Volume of the blast sound; a plain charge plays it louder.", impact = "Higher values make the blast louder.")
    float blastVolume = 0.5F;
  }
}
