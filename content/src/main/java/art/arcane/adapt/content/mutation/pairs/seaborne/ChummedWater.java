package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneCatches;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Herbalism, second ability: bait in the off hand is spent on catches to raise the bonus catch chance. */
public final class ChummedWater extends PairAbility<ChummedWater.Config> {
  private static final Set<Id> BAIT = Set.of(Id.minecraft("wheat_seeds"), Id.minecraft("beetroot_seeds"),
      Id.minecraft("melon_seeds"), Id.minecraft("pumpkin_seeds"), Id.minecraft("torchflower_seeds"), Id.minecraft("bread"),
      Id.minecraft("wheat"), Id.minecraft("carrot"), Id.minecraft("potato"), Id.minecraft("beetroot"));

  public ChummedWater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0 || !BAIT.contains(player.inventory().offHand().type())) {
      return;
    }
    fire(player, null, e.hook() == null ? player.location() : e.hook().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef bait = player.inventory().offHand();
    if (!BAIT.contains(bait.type())) {
      return Outcome.MISSED;
    }
    ItemRef spent = bait.copy();
    spent.setAmount(1);
    bait.setAmount(bait.amount() - 1);
    player.inventory().setOffHand(bait.amount() <= 0 ? AdaptApi.platform().host().items().empty() : bait);
    double chance = Math.min(1D, getConfig().baseChance * byLevel(getConfig().multiplierByLevel, use.level()));
    boolean bonus = ThreadLocalRandom.current().nextDouble() < chance;
    if (bonus) {
      SeaborneCatches.award(player, getConfig().vanillaXp);
    }
    Fx.cue(this, use.center(), new FxCue(SeaborneDeclarations.Cues.CHUM_SINK, FxArgs.builder().id("bait", spent.type())
            .flag("bonus", bonus).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.itemCrack(spent), 6, 0D, 0D, 0D, 0.15D, 0D)
        .particle(Particles.SPLASH, 4, 0D, 0.1D, 0D, 0.2D, 0.05D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.4F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Seeds, bread or a crop in your off hand are spent one per catch to raise the bonus catch chance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus catch chance per baited catch before the multiplier, as Fisher's Fantasy rolls it.", impact = "Higher values give more bonus catches.")
    double baseChance = 0.25D;
    @ConfigDoc(value = "Times the bonus catch chance bait gives at levels 1, 2 and 3.", impact = "Higher values give more bonus catches.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Vanilla XP dropped with each bonus catch.", impact = "Higher values give more XP.")
    int vanillaXp = 2;
  }
}
