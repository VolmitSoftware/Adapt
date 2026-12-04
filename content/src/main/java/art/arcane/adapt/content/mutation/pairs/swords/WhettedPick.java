package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Swords leading Pickaxe, third ability: Whetstone Ritual sharpens a pickaxe too, and each sharpness step makes you
 * break blocks faster instead of hitting harder.
 */
public final class WhettedPick extends PairAbility<WhettedPick.Config> {
  private static final String SLOT = "whetted";

  public WhettedPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
    requires(SwordsWhetstoneRitual.ID);
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedPerStepByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !Honing.freshGrindstoneClick(e) || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.ritualLevel(player) > 0 && Honing.ready(ritual, player, getConfig().ritualCooldownMillis)
        && player.level() >= getConfig().xpLevelCost) {
      fire(player, null, e.clickedBlock().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    SwordsWhetstoneRitual ritual = Honing.ritual();
    PlayerRef player = use.player();
    ItemRef pickaxe = player.inventory().mainHand();
    if (e == null || ritual == null || !ritual.applyDurabilityCost(pickaxe, getConfig().durabilityCost)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.inventory().setMainHand(pickaxe);
    player.giveExpLevels(-getConfig().xpLevelCost);
    ritual.ritualCooldown.mark(player.uuid(), getConfig().ritualCooldownMillis);
    int ticks = ritual.getBuffDurationTicks(Honing.ritualLevel(player));
    double speed = Honing.steps(ritual, player) * byLevel(getConfig().speedPerStepByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED, speed,
        AttributeOperation.ADD_MULTIPLIED_BASE, ticks);
    HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), ticks * 50L);
    ritual.ritualFx(player, Honing.ritualLevel(player));
    SwordsWhetstoneRitual.glint(player, ticks, 2);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Whetstone Ritual on a pickaxe makes you break blocks faster for the ritual's time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Break speed added per sharpness step at levels 1, 2 and 3, as a share of your base speed.", impact = "Higher values make a honed pickaxe dig faster.")
    double[] speedPerStepByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Experience levels one pickaxe sharpening costs; Whetstone Ritual's default cost.", impact = "Higher values make each sharpening cost more.")
    int xpLevelCost = 2;
    @ConfigDoc(value = "Pickaxe durability one sharpening costs; Whetstone Ritual's default cost.", impact = "Higher values wear the pickaxe faster.")
    int durabilityCost = 15;
    @ConfigDoc(value = "Time before the next sharpening of any kind, in milliseconds; Whetstone Ritual's default delay.", impact = "Higher values force more downtime between sharpenings.")
    long ritualCooldownMillis = 60_000L;
  }
}
