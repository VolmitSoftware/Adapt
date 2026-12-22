package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Crafting, second ability: the luck Hunter's Luck gives after a hit also raises your Masterwork rolls
 * for a few minutes: gear crafted plain gets a second Masterwork chance.
 */
public final class LuckyCraft extends PairAbility<LuckyCraft.Config> {
  private final Map<UUID, Long> lucky = playerState();

  public LuckyCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    requires(HunterLuck.ID, CraftingMasterwork.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, HunterLuck.ID) && player.modifier(Attributes.LUCK,
        AdaptAttributeService.get().modifierKey(HunterLuck.ID.toString(), "luck")) != null) {
      lucky.put(player.uuid(), AdaptApi.clock().millis() + getConfig().windowMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    Long until = lucky.get(player.uuid());
    ItemRef result = e.currentItem();
    if (e.isCancelled() || until == null || until < AdaptApi.clock().millis() || result == null || result.isEmpty()
        || (!CraftingMasterwork.isTool(result.type()) && !Armor.is(result)) || CraftingMasterwork.bonus(result) != null
        || HunterKit.level(player, CraftingMasterwork.ID) <= 0) {
      return;
    }
    fire(player, null, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    CraftingMasterwork masterwork = PairAbility.owned(CraftingMasterwork.ID, CraftingMasterwork.class);
    if (e == null || masterwork == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef forged = masterwork.reforge(use.player(), e.currentItem(), CraftingMasterwork.ReforgeLock.NONE,
        () -> ThreadLocalRandom.current().nextDouble());
    if (forged == null) {
      return Outcome.MISSED;
    }
    e.setCurrentItem(forged);
    cue(use.player().eyeLocation(), new FxCue(HunterPairCues.LUCKY_CRAFT, FxArgs.builder().vector("direction", use.player().eyeLocation().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hunter's Luck after a hit gives gear you craft plain a second Masterwork chance for a few minutes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Second Masterwork chance at levels 1, 2 and 3.", impact = "Higher values forge more Masterwork gear while lucky.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.4D};
    @ConfigDoc(value = "How long the luck lasts after the hit, in milliseconds.", impact = "Higher values give you longer to craft.")
    long windowMillis = 300_000L;
  }
}
