package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Agility leading Crafting, third ability: a recovery jump after a hit burns durability from one worn Masterwork piece
 * to throw up a burst of plating at once.
 */
public final class ShedPlating extends PairAbility<ShedPlating.Config> {
  private static final Id CUE_SHED = Id.adapt("agility/shed_plating");
  private static final String SLOT = "shed-plating";
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD,
      EquipmentSlot.FEET);
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);

  public ShedPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_scrap"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().armorByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onKip(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = player.inventory().armor(slot);
      if (CraftingMasterwork.bonus(piece) == null || piece.maxDamage() - piece.damage() <= getConfig().durabilityCost) {
        continue;
      }
      piece.setDamage(piece.damage() + getConfig().durabilityCost);
      player.inventory().setArmor(slot, piece);
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR,
          byLevel(getConfig().armorByLevel, use.level()), AttributeOperation.ADD_VALUE, getConfig().armorTicks);
      if (LayerPort.current().available()) {
        LayerPort.current().show(player, LayerSpec.of(AgilityMotionIds.LAYER_WIND_PLATES).value(4).forTicks((int) getConfig().armorTicks));
      }
      cue(player, new FxCue(CUE_SHED, AgilityMoves.args(this).id("item", piece.type()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        MotionRigs.plating(this, player.location(), Id.minecraft("iron_block"), true, 14, FxKind.AESTHETIC, player);
        fx.sound(Sounds.ITEM_ARMOR_EQUIP_NETHERITE, 0.8F, 1.2F);
      });
      return Outcome.lasting(player, (int) getConfig().armorTicks);
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("A recovery jump burns Masterwork durability for a burst of plating.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor of the burst at levels 1, 2 and 3.", impact = "Higher values armor you harder.")
    double[] armorByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the burst lasts.", impact = "Higher values keep it on longer.")
    long armorTicks = 100L;
    @ConfigDoc(value = "Durability burned from the Masterwork piece.", impact = "Higher values wear the piece faster.")
    int durabilityCost = 50;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
