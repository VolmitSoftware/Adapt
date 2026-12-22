package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.BarterMarks;
import art.arcane.adapt.content.adaptation.nether.NetherPiglinBroker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Stealth, second ability: piglins leave you alone while you sneak, or always at the top level, as
 * Enderveil does with endermen; Piglin Broker also credits you with barters from further away.
 */
public final class GildedShadow extends PairAbility<GildedShadow.Config> {
  private static final Id PIGLIN = Id.minecraft("piglin");

  public GildedShadow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_helmet"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().alwaysFromLevel, 1);
    statLore(v, Format.f(byLevel(getConfig().extraBrokerRangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !PIGLIN.equals(e.entity().type()) || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || (level < getConfig().alwaysFromLevel && !player.isSneaking())) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PiglinBarterEvent e) {
    NetherPiglinBroker broker = PairAbility.owned(NetherPiglinBroker.ID, NetherPiglinBroker.class);
    if (e.isCancelled() || e.outcome().isEmpty() || broker == null || !broker.isEnabled()) {
      return;
    }
    double reach = NetherKit.BROKER_RANGE + getConfig().extraBrokerRangeByLevel[getConfig().extraBrokerRangeByLevel.length - 1];
    PlayerRef player = NetherPiglinBroker.findBroker(this, e.piglin(), reach);
    if (player == null || broker.getActiveLevel(player) <= 0) {
      return;
    }
    int level = getActiveLevel(player);
    double distance = Math.sqrt(player.location().distanceSquared(e.piglin().location()));
    if (level <= 0 || distance <= NetherKit.BROKER_RANGE
        || distance > NetherKit.BROKER_RANGE + byLevel(getConfig().extraBrokerRangeByLevel, level)) {
      return;
    }
    fire(player, e.piglin(), e.piglin().location(), Mutations.farmed(player, e.piglin()), e);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityTargetEvent target = context(EntityTargetEvent.class);
    if (target != null) {
      target.setCancelled(true);
      cue(player.location().add(0D, 1D, 0D), new FxCue(NetherDeclarations.Cues.IDLE_GLINT, FxArgs.EMPTY),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .burst(Particles.WAX_ON, 4, 0.4D));
      return Outcome.INSTANT;
    }
    PiglinBarterEvent barter = context(PiglinBarterEvent.class);
    NetherPiglinBroker broker = PairAbility.owned(NetherPiglinBroker.ID, NetherPiglinBroker.class);
    if (barter == null || broker == null) {
      return Outcome.MISSED;
    }
    int brokerLevel = broker.getActiveLevel(player);
    boolean improved = NetherPiglinBroker.improve(this, barter.piglin(), player, barter.outcome(),
        broker.getExtraRollChance(brokerLevel), broker.getRareBonusChance(brokerLevel), broker.getAmountMultiplier(brokerLevel));
    return improved ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    BarterMarks.spawned(this, e);
  }

  @ConfigDescription("Piglins ignore you while you sneak, or always at the top level, and Piglin Broker reaches further.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "First level at which piglins ignore you even when you are not sneaking.", impact = "Lower values give the always-on veil sooner; 4 or more keeps it sneak-only.")
    int alwaysFromLevel = 3;
    @ConfigDoc(value = "Blocks added to Piglin Broker's range for crediting your barters, at levels 1, 2 and 3.", impact = "Higher values let you broker barters from further away.")
    double[] extraBrokerRangeByLevel = {8D, 12D, 16D};
  }
}
