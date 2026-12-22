package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.CraftingProvisioner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/** Crafting leading Taming, second ability: food you craft with Provisioner feeds your pets, healing well and speeding them. */
public final class CraftedTreats extends PairAbility<CraftedTreats.Config> {
  private static final DataKey<Byte> TREAT = DataKey.adapt("crafted_treat", DataCodecs.BYTE);
  private static final Id SPEED = Id.minecraft("speed");

  public CraftedTreats(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().speedMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    PlayerRef player = e.player();
    if (FoodMarks.food(e.result(), getConfig().dishes) && getActiveLevel(player) > 0
        && Parents.learned(player, CraftingProvisioner.ID)) {
      e.setResult(FoodMarks.marked(e.result(), TREAT, (byte) 1));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef treat = player.inventory().mainHand();
    if (e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef pet) || !player.uuid().equals(pet.tameOwner())
        || treat.data().get(TREAT) == null || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, null, pet.location(), false, pet)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    PlayerRef player = use.player();
    ItemRef treat = player.inventory().mainHand();
    if (pet == null || treat.data().get(TREAT) == null) {
      return Outcome.MISSED;
    }
    double max = pet.hasAttribute(Attributes.MAX_HEALTH) ? pet.attributeValue(Attributes.MAX_HEALTH) : pet.health();
    pet.setHealth(Math.min(max, pet.health() + getConfig().healing));
    pet.addEffect(EffectInstance.of(SPEED, (int) (byLevel(getConfig().speedMillisByLevel, use.level()) / 50L),
        getConfig().speedAmplifier));
    FidelityKit.fly(treat.copyWithAmount(1), player.eyeLocation(), pet);
    player.inventory().setMainHand(treat.amount() > 1 ? treat.copyWithAmount(treat.amount() - 1)
        : AdaptApi.platform().host().items().empty());
    cue(pet.location().add(0, pet.height() * 0.7D, 0), FxCue.of(CraftingPairCues.TREAT_EAT), FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.particle(Particles.HEART, 3, 0, 0.2D, 0, 0.25D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Food you craft with Provisioner can be fed to your pets, healing them well and lending them Pack Leader Aura's speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a treat speeds the pet at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep pets fast for longer.")
    long[] speedMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "Health a treat restores, twice what a plain feed gives.", impact = "Higher values heal pets more per treat.")
    double healing = 8D;
    @ConfigDoc(value = "Speed amplifier a treat gives, 0 for Speed I.", impact = "Higher values make pets faster.")
    int speedAmplifier = 0;
    @ConfigDoc(value = "Dishes that count as food besides what the server calls edible, as ids without the minecraft prefix.", impact = "Adding ids lets more crafts become treats.")
    List<String> dishes = new ArrayList<>(List.of("bread", "cookie", "pumpkin_pie", "cake", "baked_potato",
        "mushroom_stew", "beetroot_soup", "rabbit_stew"));
  }
}
