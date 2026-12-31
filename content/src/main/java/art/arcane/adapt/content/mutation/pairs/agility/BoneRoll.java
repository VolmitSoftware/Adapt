package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Trag'Oul, third ability: a fall too long for Untouchable's roll is still rolled on bones from your
 * inventory, one bone taking part of the fall off, as Marrow Armor spends them.
 */
public final class BoneRoll extends PairAbility<BoneRoll.Config> {
  private static final Id CUE = Id.adapt("agility/bone_roll");
  private static final Id BONE = Id.minecraft("bone");

  public BoneRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));

  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().absorbedByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().healthCostByLevel, level), 1), 2);
    statLore(v, Format.f(byLevel(getConfig().extrasByLevel, level)), 3);
  }

  /** A deliberate swap pays for one more move. Ordinary movement never spends health. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    Skyrunner sky = AgilityMoves.skyrunner();
    if (level <= 0 || sky == null || sky.getActiveLevel(player) <= 0 || player.isOnGround() || player.isInWater()
        || player.isGliding() || player.isFlying() || player.vehicle() != null || !player.gameMode().isSurvivalLike()
        || !Integer.valueOf(0).equals(sky.charges.get(player.uuid()))
        || AgilityMoves.Airtime.count(player, getId()) >= byLevel(getConfig().extrasByLevel, level)) {
      return;
    }
    double price = byLevel(getConfig().healthCostByLevel, level);
    if (price <= 0D || !Double.isFinite(price) || player.health() < price + Math.max(1D, getConfig().floor)
        || !sky.refundCharge(player)) {
      return;
    }
    e.setCancelled(true);
    AgilityMoves.Airtime.take(player, getId(), byLevel(getConfig().extrasByLevel, level));
    player.setHealth(player.health() - price);
    cue(player, new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.WHITE_ASH, 4, 0.18D)
            .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.55F, 1.4F));
  }

  /** Runs after Untouchable's HIGHEST roll, on the falls it left alone. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && e.damage() > 0D
        && getActiveLevel(player) > 0 && AgilityMoves.level(AgilityMoves.untouchable(), player) > 0
        && player.inventory().containsAtLeast(bone(), 1)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null || e.isCancelled() || !TragoulMarrow.takeBones(player, bone(), 1)) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().absorbedByLevel, use.level())));
    cue(player, new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.WHITE_ASH, 10, 0.4D)
        .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 1F));
    return Outcome.INSTANT;
  }

  /** A plain bone; renamed or otherwise changed bones are never spent. */
  private static ItemRef bone() {
    return AdaptApi.platform().host().items().create(BONE);
  }

  @ConfigDescription("When out of air charges, swap hands to buy one with health. A bone softens long falls.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall a bone takes off at levels 1, 2 and 3.", impact = "Higher values make long falls safer.")
    double[] absorbedByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Health points paid for a fresh midair charge.", impact = "Higher values make extra moves riskier.")
    double[] healthCostByLevel = {2D, 1.5D, 1D};
    @ConfigDoc(value = "Extra charges per airtime.", impact = "Higher values allow longer crossings.")
    int[] extrasByLevel = {2, 3, 4};
    @ConfigDoc(value = "Health points left after spending blood.", impact = "Higher values protect more health.")
    double floor = 4D;
  }
}
