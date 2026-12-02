package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Enchanting leading Architect, second ability: laying blocks with a book in your off hand charges that book. */
public final class BuildersEcho extends PairAbility<BuildersEcho.Config> {
  private final Map<UUID, Integer> laid = new ConcurrentHashMap<>();

  public BuildersEcho(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerChargeByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || EnchantingPairKit.bookHand(player, false, true) == null) {
      return;
    }
    // Placing where a placed block was just broken is a place-and-break loop, as Architect's own XP sees it.
    fire(player, null, e.block().center(), XpProvenance.placeXpMultiplier(getSkill(), e.block()) <= 0D, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int count = laid.merge(player.uuid(), 1, Integer::sum);
    if (count < byLevel(getConfig().blocksPerChargeByLevel, use.level())) {
      return Outcome.MISSED;
    }
    laid.remove(player.uuid());
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, getConfig().echoPerCharge)) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, use.center(), player, Hand.OFF_HAND, AdaptParticles.ROCK_CHIP, AdaptParticles.GLYPH, null,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    laid.remove(e.player().uuid());
  }

  @ConfigDescription("Laying blocks with an enchanted book in your off hand charges that book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks laid for one charge at levels 1, 2 and 3.", impact = "Lower values charge books faster.")
    int[] blocksPerChargeByLevel = {8, 6, 4};
    @ConfigDoc(value = "Echo of Knowledge points in one charge; 120 points raise one enchantment a level.", impact = "Higher values charge books faster.")
    int echoPerCharge = 5;
  }
}
