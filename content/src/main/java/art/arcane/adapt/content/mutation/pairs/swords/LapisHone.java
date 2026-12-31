package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Swords leading Enchanting, second ability: with lapis lazuli in the off hand, Whetstone Ritual is paid in lapis
 * instead of experience levels.
 */
public final class LapisHone extends PairAbility<LapisHone.Config> {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  public LapisHone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(SwordsWhetstoneRitual.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lapisPerLevelByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !Honing.freshGrindstoneClick(e) || !SwordsKit.isSword(player.inventory().mainHand())
        || !LAPIS.equals(player.inventory().offHand().type())) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.ritualLevel(player) > 0 && Honing.ready(ritual, player, getConfig().ritualCooldownMillis)) {
      fire(player, null, e.clickedBlock().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    SwordsWhetstoneRitual ritual = Honing.ritual();
    PlayerRef player = use.player();
    ItemRef lapis = player.inventory().offHand();
    int cost = lapisCost(use.level());
    ItemRef sword = player.inventory().mainHand();
    if (e == null || ritual == null || !LAPIS.equals(lapis.type()) || lapis.amount() < cost
        || !ritual.applyDurabilityCost(sword, getConfig().durabilityCost)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    if (e.clickedBlock() != null) {
      FidelityKit.fly(lapis.copyWithAmount(cost), player.location().add(0, 1, 0), e.clickedBlock().center());
    }
    player.inventory().setMainHand(sword);
    player.inventory().setOffHand(lapis.amount() == cost ? AdaptApi.platform().host().items().empty()
        : lapis.copyWithAmount(lapis.amount() - cost));
    int ticks = ritual.getBuffDurationTicks(Honing.ritualLevel(player));
    Honing.sharpen(ritual, player, Honing.steps(ritual, player), ticks, getConfig().ritualCooldownMillis);
    return Outcome.lasting(player, ticks);
  }

  /** Lapis one sharpening costs at {@code level}: the lapis per experience level times the ritual's level cost. */
  int lapisCost(int level) {
    return Math.max(1, byLevel(getConfig().lapisPerLevelByLevel, level) * getConfig().xpLevelCost);
  }

  @ConfigDescription("With lapis in the off hand, Whetstone Ritual costs lapis instead of experience levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lapis paid for each experience level of the ritual's cost at levels 1, 2 and 3.", impact = "Lower values make lapis sharpening cheaper.")
    int[] lapisPerLevelByLevel = {3, 2, 1};
    @ConfigDoc(value = "Experience levels the ritual costs; Whetstone Ritual's default cost.", impact = "Higher values make each lapis sharpening cost more lapis.")
    int xpLevelCost = 2;
    @ConfigDoc(value = "Sword durability one sharpening costs; Whetstone Ritual's default cost.", impact = "Higher values wear the blade faster.")
    int durabilityCost = 15;
    @ConfigDoc(value = "Time before the next sharpening of any kind, in milliseconds; Whetstone Ritual's default delay.", impact = "Higher values force more downtime between sharpenings.")
    long ritualCooldownMillis = 60_000L;
  }
}
