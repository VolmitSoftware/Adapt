package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import java.util.function.Consumer;

/**
 * Stealth leading Excavation, first ability: with no gunpowder in hand, a Smoke Pellet can throw dirt, sand, gravel or
 * other soft ground from your hand. The dust cloud is smaller but blinds longer.
 */
public final class DustCloud extends SmokeAbility<DustCloud.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final int BASE_BLIND_TICKS = 40;

  public DustCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().sizeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().extraBlindMillisByLevel, level), 1), 2);
  }

  @Override
  protected void claim(PlayerRef player, long press, Consumer<SmokeThrow.Cloud> thrown) {
    PlayerInventoryRef inventory = player.inventory();
    if (SmokeThrow.GUNPOWDER.equals(inventory.mainHand().type()) || SmokeThrow.GUNPOWDER.equals(inventory.offHand().type())) {
      throwing.claim(this, player, press, thrown);
      return;
    }
    int level = getActiveLevel(player);
    throwing.claim(this, player, press, ExcavationSoftFall::isSoftGround, byLevel(getConfig().sizeByLevel, level), thrown);
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null || SmokeThrow.GUNPOWDER.equals(cloud.ammo())) {
      return Outcome.MISSED;
    }
    int blind = BASE_BLIND_TICKS + (int) (byLevel(getConfig().extraBlindMillisByLevel, use.level()) / 50L);
    cloud.each((int left) -> {
      for (LivingRef inside : cloud.occupants(getConfig().maxTargets)) {
        if (!inside.uuid().equals(cloud.thrower().uuid()) && canDamageTarget(cloud.thrower(), inside)) {
          inside.addEffect(EffectInstance.of(BLINDNESS, blind, 0).withParticles(false).withIcon(false));
        }
      }
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Smoke Pellet can throw soft ground from your hand when you have no gunpowder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Size of the dust cloud against a gunpowder one at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] sizeByLevel = {0.6D, 0.7D, 0.8D};
    @ConfigDoc(value = "Extra blindness the dust gives at levels 1, 2 and 3, in milliseconds.", impact = "Higher values blind hunters longer.")
    long[] extraBlindMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Most creatures blinded on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;
  }
}
