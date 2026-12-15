package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Enchanting leading Chronos, first ability: enchanted books you carry slowly age, gaining Echo of Knowledge charge. */
public final class AgedTomes extends PairAbility<AgedTomes.Config> {
  private final Map<UUID, Long> due = new ConcurrentHashMap<>();

  public AgedTomes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("candle"));
    setInterval(10_000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ageMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().chargeShareByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> age(player, now));
      }
    }
  }

  private void age(PlayerRef player, long now) {
    int level = getActiveLevel(player);
    if (!player.isOnline() || level <= 0) {
      due.remove(player.uuid());
      return;
    }
    long interval = byLevel(getConfig().ageMillisByLevel, level);
    Long next = due.putIfAbsent(player.uuid(), now + interval);
    if (next == null || next > now) {
      return;
    }
    due.put(player.uuid(), now + interval);
    int gain = (int) Math.round(EnchantingPairKit.ECHO_THRESHOLD * byLevel(getConfig().chargeShareByLevel, level));
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (!EnchantingPairKit.isChargeableBook(item)) {
        continue;
      }
      ItemRef aged = item.copy();
      EnchantingEchoes.Charge charge = EnchantingEchoes.charge(aged, gain, EnchantingPairKit.ECHO_THRESHOLD);
      if (charge.changed()) {
        inventory.setItem(slot, aged);
        EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_AGED_TICK, FxArgs.EMPTY,
            FxPriority.AMBIENT, player, (FxEmitter fallback) -> fallback.only(player).particle(Particles.ENCHANT, 3, 0, 1D, 0, 0.2D, 0.25D));
        if (charge.upgraded() != null) {
          EnchantingEchoes.announce(player, charge.upgraded());
        }
      }
    }
  }

  /** The aging runs on its own clock; nothing fires this. */
  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    due.remove(e.player().uuid());
  }

  @ConfigDescription("Enchanted books you carry slowly gain Echo of Knowledge charge over time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds between agings at levels 1, 2 and 3.", impact = "Lower values age books faster.")
    long[] ageMillisByLevel = {900_000L, 720_000L, 600_000L};
    @ConfigDoc(value = "Share of one enchantment level each aging adds at levels 1, 2 and 3.", impact = "Higher values age books faster.")
    double[] chargeShareByLevel = {0.05D, 0.08D, 0.1D};
  }
}
