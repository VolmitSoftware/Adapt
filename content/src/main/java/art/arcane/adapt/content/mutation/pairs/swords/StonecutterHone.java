package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectStonecutterSavant;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.input.Subscription;

/**
 * Swords leading Architect, third ability: Whetstone Ritual can be done on the stonecutter Stonecutter Savant
 * carries, anywhere you stand, by sneaking and using the sword on the air; the sharpening lasts longer.
 */
public final class StonecutterHone extends PairAbility<StonecutterHone.Config> {
  private static final Id STONECUTTER = Id.minecraft("stonecutter");

  private Subscription honeKey = Subscription.NONE;

  public StonecutterHone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stonecutter"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
    statLore(v, getConfig().xpLevelCost + getConfig().extraXpLevels, 2);
  }

  @Override
  protected void onRuntimeActivated() {
    honeKey = BindingRoute.on(this, SwordsDeclarations.BIND_STONECUTTER_HONE, (PlayerRef p) -> activate(p, false, null));
  }

  @Override
  public void unregister() {
    honeKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_AIR) {
      return;
    }
    if (!BindingRoute.vanilla(e.player(), SwordsDeclarations.BIND_STONECUTTER_HONE)) {
      return;
    }
    activate(e.player(), true, e);
  }

  private void activate(PlayerRef player, boolean gesture, @Nullable PlayerInteractEvent e) {
    if (getActiveLevel(player) <= 0 || (gesture && !player.isSneaking()) || !SwordsKit.isSword(player.inventory().mainHand())
        || !carriesStonecutter(player) || SwordsKit.level(player, ArchitectStonecutterSavant.ID) <= 0) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.ritualLevel(player) > 0 && Honing.ready(ritual, player, getConfig().ritualCooldownMillis)
        && player.level() >= getConfig().xpLevelCost + getConfig().extraXpLevels) {
      fire(player, null, player.location(), false, e == null ? new Pressed() : e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    SwordsWhetstoneRitual ritual = Honing.ritual();
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if ((e == null && context(Pressed.class) == null) || ritual == null
        || !ritual.applyDurabilityCost(sword, getConfig().durabilityCost)) {
      return Outcome.MISSED;
    }
    if (e != null) {
      e.setCancelled(true);
    }
    player.inventory().setMainHand(sword);
    player.giveExpLevels(-(getConfig().xpLevelCost + getConfig().extraXpLevels));
    int ticks = (int) Math.round(ritual.getBuffDurationTicks(Honing.ritualLevel(player))
        * (1D + byLevel(getConfig().longerByLevel, use.level())));
    Honing.sharpen(ritual, player, Honing.steps(ritual, player), ticks, getConfig().ritualCooldownMillis);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_STONECUTTER, null, 0, 20);
    return Outcome.lasting(player, ticks);
  }

  private static boolean carriesStonecutter(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    return STONECUTTER.equals(inventory.offHand().type()) || inventory.contains(STONECUTTER, 1);
  }

  private record Pressed() {
  }

  @ConfigDescription("Sneak and use a sword on the air with a stonecutter carried to grind Whetstone Ritual anywhere.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer a stonecutter sharpening lasts than the ritual's own at levels 1, 2 and 3.", impact = "Higher values keep the stonecutter edge longer.")
    double[] longerByLevel = {0D, 0.25D, 0.5D};
    @ConfigDoc(value = "Experience levels the ritual costs; Whetstone Ritual's default cost.", impact = "Higher values make each sharpening cost more.")
    int xpLevelCost = 2;
    @ConfigDoc(value = "Experience levels a stonecutter sharpening costs on top of the ritual's.", impact = "Higher values make sharpening away from a grindstone dearer.")
    int extraXpLevels = 1;
    @ConfigDoc(value = "Sword durability one sharpening costs; Whetstone Ritual's default cost.", impact = "Higher values wear the blade faster.")
    int durabilityCost = 15;
    @ConfigDoc(value = "Time before the next sharpening of any kind, in milliseconds; Whetstone Ritual's default delay.", impact = "Higher values force more downtime between sharpenings.")
    long ritualCooldownMillis = 60_000L;
  }
}
