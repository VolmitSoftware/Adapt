package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * TragOul leading Crafting, second ability: once your loose bones run out, Marrow Armor breaks a bone block into nine
 * charges and spends those, each soaking a larger share of the hit than a bone. The charges left are kept on you.
 */
public final class BoneBlockMarrow extends PairAbility<BoneBlockMarrow.Config> {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final DataKey<Integer> CHARGES = DataKey.adapt("bone-block-marrow-charges", DataCodecs.INT);
  private static final int CHARGES_PER_BLOCK = 9;

  public BoneBlockMarrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.finalDamage() < getConfig().minimumDamage
        || getActiveLevel(player) <= 0 || MarrowSpends.level(player) <= 0 || !MarrowSpends.outOfBones(player)
        || (charges(player) <= 0 && MarrowSpends.count(player, BONE_BLOCK) <= 0)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    double share = MarrowSpends.absorbShare(player);
    if (e == null || share <= 0D) {
      return Outcome.MISSED;
    }
    int charges = charges(player);
    if (charges <= 0) {
      if (MarrowSpends.count(player, BONE_BLOCK) <= 0) {
        return Outcome.MISSED;
      }
      if (player.gameMode() != GameMode.CREATIVE) {
        player.inventory().removeSimilar(AdaptApi.platform().host().items().create(BONE_BLOCK), 1);
      }
      charges = CHARGES_PER_BLOCK;
    }
    boolean cracked = charges == CHARGES_PER_BLOCK;
    player.data().set(CHARGES, charges - 1);
    notches(player, charges - 1);
    MarrowSpends.soften(e, Math.min(getConfig().maximumShare, share + byLevel(getConfig().extraShareByLevel, use.level())));
    TragoulCues.play(this, player.location().add(0D, 1D, 0D),
        cracked ? TragOulDeclarations.CUE_BONE_BLOCK_CRACK : TragOulDeclarations.CUE_MARROW_CRACK, FxArgs.EMPTY,
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.WHITE_ASH, 12, 0D, 0D, 0D, 0.4D, 0.02D)
            .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.7F, 0.9F));
    return Outcome.INSTANT;
  }

  /** The heavy bone-block plate set on the marrow layer, one notch per charge left. */
  private static void notches(PlayerRef player, int left) {
    if (left <= 0) {
      TragoulCues.hideLayer(player, TragOulDeclarations.LAYER_BONE_BLOCK_MARROW);
    } else {
      TragoulCues.layer(player, LayerSpec.of(TragOulDeclarations.LAYER_BONE_BLOCK_MARROW).value(left));
    }
  }

  static int charges(PlayerRef player) {
    return Math.max(0, player.data().getOrDefault(CHARGES, 0));
  }

  @ConfigDescription("Out of loose bones, Marrow Armor breaks a bone block into nine stronger charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit a bone block charge soaks on top of a bone's, at levels 1, 2 and 3.", impact = "Higher values make bone blocks soak more.")
    double[] extraShareByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Most of a hit one charge can soak.", impact = "Keeps hits from being soaked away entirely.")
    double maximumShare = 0.85D;
    @ConfigDoc(value = "Smallest hit, after armor, that spends a charge.", impact = "Higher values save charges for real hits.")
    double minimumDamage = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{2_500L, 2_500L, 2_500L};
    }
  }
}
