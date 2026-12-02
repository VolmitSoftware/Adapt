package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Enchanting leading Brewing, first ability: enchanting an item with a potion in your off hand soaks the potion into
 * it; while you wear or hold the item you have that effect at level I, for a set time of use in total.
 */
public final class SteepedEnchant extends PairAbility<SteepedEnchant.Config> {
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final DataKey<String> STEEP = DataKey.adapt("enchanting-steeped-effect", DataCodecs.STRING);
  private static final DataKey<Long> LEFT = DataKey.adapt("enchanting-steeped-left", DataCodecs.LONG);
  private static final EquipmentSlot[] WORN = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
      EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private static final long PULSE_MILLIS = 2_000L;

  public SteepedEnchant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().useMillisByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty() || e.item().data().has(STEEP)
        || Potions.effects(player.inventory().offHand()).isEmpty()) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EffectInstance> effects = Potions.effects(player.inventory().offHand());
    InventoryRef menu = player.openMenuInventory();
    if (effects.isEmpty() || menu == null || context(EnchantItemEvent.class) == null) {
      return Outcome.MISSED;
    }
    Id effect = effects.getFirst().type();
    long millis = byLevel(getConfig().useMillisByLevel, use.level());
    player.inventory().setOffHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE));
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef item = menu.equals(player.openMenuInventory()) ? menu.item(0) : null;
      if (ItemKinds.isItem(item) && !item.data().has(STEEP)) {
        ItemRef steeped = item.copy();
        steeped.data().set(STEEP, effect.toString());
        steeped.data().set(LEFT, millis);
        showSteep(steeped, effect, millis, millis);
        menu.setItem(0, steeped);
      }
    }, 1L);
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_STEEP_SOAK, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.WITCH, 10, 0, 0.3D, 0, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** The soaked potion as a component: its effect, time left and full time, drawn as a bar and a tinted glint. */
  private static void showSteep(ItemRef item, Id effect, long left, long full) {
    if (EnchantingCues.registered()) {
      EnchantingDeclarations.STEEPED.write(item, effect + "|" + left + "|" + Math.max(left, full));
    }
  }

  /** Gives the effect of the first steeped item worn or held and spends the pulse from its time. */
  private void pulse(PlayerRef player) {
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    for (EquipmentSlot slot : WORN) {
      ItemRef item = player.equipment(slot);
      String effect = ItemKinds.isItem(item) ? item.data().get(STEEP) : null;
      if (effect == null) {
        continue;
      }
      player.addEffect(EffectInstance.of(Id.parse(effect), (int) (PULSE_MILLIS / 50L) + 40, 0));
      ItemRef spent = item.copy();
      long left = item.data().getOrDefault(LEFT, 0L) - PULSE_MILLIS;
      if (left <= 0L) {
        spent.data().remove(STEEP);
        spent.data().remove(LEFT);
        if (EnchantingCues.registered()) {
          EnchantingDeclarations.STEEPED.remove(spent);
        }
      } else {
        spent.data().set(LEFT, left);
        showSteep(spent, Id.parse(effect), left, byLevel(getConfig().useMillisByLevel, getActiveLevel(player)));
      }
      player.setEquipment(slot, spent);
      return;
    }
  }

  @ConfigDescription("Enchanting with a potion in your off hand soaks its effect into the item for a time of use.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds of use the soaked effect lasts at levels 1, 2 and 3.", impact = "Higher values keep the effect longer.")
    long[] useMillisByLevel = {300_000L, 600_000L, 1_200_000L};
  }
}
