package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Architect leading Brewing, second ability: drinking or throwing the last potion of a kind in your hand refills it
 * with the same brew from the bundles, backpacks and shulker boxes Supply Line reads.
 */
public final class PotionSupplyLine extends PairAbility<PotionSupplyLine.Config> {
  private static final Set<String> POTIONS = Set.of("potion", "splash_potion", "lingering_potion");
  private final MinuteBudget budget = new MinuteBudget();

  public PotionSupplyLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().refillsPerMinuteByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    watch(e.player(), e.item(), e.hand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    if (e.projectile().shooter() instanceof PlayerRef player) {
      ItemRef main = player.inventory().mainHand();
      watch(player, e.projectile().item(), main != null && main.isSimilar(e.projectile().item()) ? Hand.MAIN_HAND : Hand.OFF_HAND);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    budget.forget(e.player().uuid());
  }

  private void watch(PlayerRef player, ItemRef used, Hand hand) {
    if (used == null || used.isEmpty() || !POTIONS.contains(used.type().path()) || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef held = player.inventory().hand(hand);
    if (held != null && !held.isEmpty() && held.amount() > 1) {
      return;
    }
    ItemRef template = used.copyWithAmount(1);
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef now = player.inventory().hand(hand);
      if (now == null || now.isEmpty() || now.type().equals(Id.minecraft("glass_bottle"))) {
        fire(player, null, player.location(), false, new Refill(template, hand));
      }
    }, 1);
  }

  /** The brew to find and the hand it goes back into. */
  record Refill(ItemRef template, Hand hand) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Refill refill = context(Refill.class);
    PlayerRef player = use.player();
    ArchitectSupplyLine supply = ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    if (refill == null || supply == null
        || budget.left(player.uuid(), byLevel(getConfig().refillsPerMinuteByLevel, use.level())) <= 0) {
      return Outcome.MISSED;
    }
    ItemRef pulled = supply.pullFromContainers(player, refill.template());
    if (pulled == null || pulled.isEmpty()) {
      return Outcome.MISSED;
    }
    ItemRef bottle = player.inventory().hand(refill.hand());
    player.inventory().setHand(refill.hand(), pulled);
    if (bottle != null && !bottle.isEmpty()) {
      Erasing.give(player, bottle, player.world().blockAt(player.location()));
    }
    budget.spend(player.uuid(), 1);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.SUPPLY_FLICK), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.WAX_ON, 6, 0, 0, 0, 0.3D, 0)
        .sound(Sounds.ITEM_BUNDLE_REMOVE_ONE, 0.5F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Using your last potion of a kind refills it from the containers you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most potion refills a minute at levels 1, 2 and 3.", impact = "Higher values keep long fights supplied.")
    int[] refillsPerMinuteByLevel = {4, 8, 12};
  }
}
