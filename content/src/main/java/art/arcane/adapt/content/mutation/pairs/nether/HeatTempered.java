package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeFeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Blocking, third ability: blocking a fire hit or a blaze shot feeds you as Blaze Leech does and
 * repairs your shield a little.
 */
public final class HeatTempered extends PairAbility<HeatTempered.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");

  public HeatTempered(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint_and_steel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isBlocking() || !fiery(e.damager()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    NetherBlazeFeed.feed(this, player, getConfig().foodRestore, getConfig().saturationRestore, getConfig().regenTicks, 0, true);
    boolean offHand = BlockingShields.isShield(player.inventory().offHand());
    ItemRef shield = offHand ? player.inventory().offHand() : player.inventory().mainHand();
    cue(player, new FxCue(NetherDeclarations.Cues.SHIELD_TEMPER, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC,
        player,
        (FxEmitter fallback) -> {
        });
    if (BlockingShields.isShield(shield) && shield.damage() > 0) {
      shield.setDamage(Math.max(0, shield.damage() - byLevel(getConfig().repairByLevel, use.level())));
      if (offHand) {
        player.inventory().setOffHand(shield);
      } else {
        player.inventory().setMainHand(shield);
      }
    }
    return Outcome.INSTANT;
  }

  static boolean fiery(EntityRef damager) {
    if (damager.has(EntityTrait.FIREBALL) || damager.fireTicks() > 0) {
      return true;
    }
    ItemRef weapon = damager instanceof LivingRef living ? living.equipment(EquipmentSlot.MAIN_HAND) : null;
    return weapon != null && weapon.enchantmentLevel(FIRE_ASPECT) > 0;
  }

  @ConfigDescription("Blocking fire feeds you as Blaze Leech does and mends your shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield durability restored per blocked fire hit, at levels 1, 2 and 3.", impact = "Higher values keep the shield whole longer.")
    int[] repairByLevel = {4, 6, 8};
    @ConfigDoc(value = "Hunger a blocked fire hit restores.", impact = "Higher values fill you more.")
    double foodRestore = 1D;
    @ConfigDoc(value = "Saturation a blocked fire hit restores.", impact = "Higher values keep you full longer.")
    double saturationRestore = 0.6D;
    @ConfigDoc(value = "Regeneration a blocked fire hit gives, in ticks.", impact = "Higher values heal more.")
    int regenTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{1500L, 1500L, 1500L};
    }
  }
}
