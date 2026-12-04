package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoOfKnowledge;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Enchanting, first ability: crops picked with Harvest &amp; Replant drop a little experience; with an
 * enchanted book in hand that experience charges Echo of Knowledge faster instead.
 */
public final class HarvestLore extends PairAbility<HarvestLore.Config> {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final Id XP_BOTTLE = Id.minecraft("experience_bottle");
  private final Map<UUID, Integer> picked = new ConcurrentHashMap<>();

  public HarvestLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(HarvestMoon.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cropsPerPointByLevel, level), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().chargeFactorByLevel, level), 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef target = HerbalismParts.replantTarget(e);
    if (target == null) {
      return;
    }
    List<HerbalismG2Parts.Watched> natural = new ArrayList<>();
    for (HerbalismG2Parts.Watched crop : HerbalismG2Parts.replantReach(player, target)) {
      if (!Mutations.farmedHarvest(crop.block())) {
        natural.add(crop);
      }
    }
    HerbalismG2Parts.afterReplant(player, natural, HerbalismG2Parts.REPLANT_SETTLE_TICKS,
        (List<BlockRef> replanted) -> fire(player, null, target.center(), false, new Picked(replanted.size())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    picked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Picked crops = context(Picked.class);
    if (crops == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int perPoint = Math.max(1, byLevel(getConfig().cropsPerPointByLevel, use.level()));
    int total = picked.merge(player.uuid(), crops.count(), Integer::sum);
    int points = total / perPoint;
    picked.put(player.uuid(), total % perPoint);
    if (points <= 0) {
      return Outcome.MISSED;
    }
    if (!charge(player, points, byLevel(getConfig().chargeFactorByLevel, use.level()))) {
      player.world().spawnExperience(use.center().position(), points);
    } else if (ExcavationFidelity.flyIn(AdaptApi.platform().host().items().create(XP_BOTTLE, Math.min(8, points)),
        use.center(), player, Sounds.ITEM_BOOK_PAGE_TURN)) {
      HerbalismFidelity.cue(this, player, "xp_fold", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter ignored) -> {
          });
    }
    HerbalismFidelity.cue(this, use.center(), "lore_glean", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private boolean charge(PlayerRef player, int points, double factor) {
    EnchantingEchoOfKnowledge echo = PairAbility.owned(EnchantingEchoOfKnowledge.ID, EnchantingEchoOfKnowledge.class);
    ItemRef held = player.inventory().mainHand();
    int echoLevel = HerbalismParts.level(EnchantingEchoOfKnowledge.ID, player);
    if (echo == null || echoLevel <= 0 || held == null || !ENCHANTED_BOOK.equals(held.type()) || held.storedEnchantments().isEmpty()) {
      return false;
    }
    ItemRef book = held.copy();
    int gain = Math.max(1, (int) Math.round(points * echo.getChargeRate(echoLevel) * factor));
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(book, gain, Math.max(1, getConfig().chargeThreshold));
    if (!charge.changed()) {
      return false;
    }
    player.inventory().setMainHand(book);
    if (charge.upgraded() != null) {
      EnchantingEchoes.announce(player, charge.upgraded());
    }
    return true;
  }

  private record Picked(int count) {
  }

  @ConfigDescription("Harvest & Replant crops drop experience; an enchanted book in hand takes it as Echo of Knowledge charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crops picked for each experience point at levels 1, 2 and 3.", impact = "Lower values pay experience more often.")
    int[] cropsPerPointByLevel = {5, 4, 3};
    @ConfigDoc(value = "How many times Echo of Knowledge's charge rate that experience charges a held book at levels 1, 2 and 3.", impact = "Higher values upgrade books sooner.")
    double[] chargeFactorByLevel = {1.5D, 2D, 2D};
    @ConfigDoc(value = "Charge an enchantment needs to rise, as Echo of Knowledge counts it.", impact = "Higher values make each upgrade take longer.")
    int chargeThreshold = 120;
  }
}
