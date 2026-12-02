package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Swords, second ability: a servant raised while you hold a sword in your off hand carries a copy of
 * it, enchantments and all, fights in melee and deals part of the sword's damage.
 */
public final class ArmedServant extends ServantRaiseAbility<ArmedServant.Config> {
  private static final int MAX_TRACKED = 256;

  private final Map<UUID, Double> armed = new ConcurrentHashMap<>();

  public ArmedServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return sword(player.inventory().offHand());
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    ItemRef sword = use.player().inventory().offHand();
    if (servant == null || !servant.isValid() || !sword(sword)) {
      return Outcome.MISSED;
    }
    ItemRef copy = sword.copyWithAmount(1);
    servant.setEquipment(EquipmentSlot.MAIN_HAND, copy);
    servant.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);
    if (armed.size() >= MAX_TRACKED) {
      armed.keySet().removeIf((UUID id) -> {
        EntityRef entity = AdaptApi.platform().host().entity(id);
        return entity == null || !entity.isValid() || entity.isDead();
      });
    }
    armed.put(servant.uuid(), byLevel(getConfig().damageShareByLevel, use.level()));
    PlayerRef player = use.player();
    ServantRise.mark(servant, player.uuid(), ServantRise.BADGE_BLADE);
    Loc hand = servant.location().add(0, 1.2D, 0);
    TragoulCues.play(this, hand, TragOulDeclarations.CUE_ARMED,
        TragoulCues.toward(hand, player.location().add(0, 1.2D, 0)).build(), FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof MobRef servant)) {
      return;
    }
    Double share = armed.get(servant.uuid());
    if (share != null) {
      e.setDamage(e.damage() * share);
    }
  }

  private static boolean sword(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_sword");
  }

  @ConfigDescription("A servant raised with a sword in your off hand fights with a copy of it at part of its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the sword's hit the servant deals at levels 1, 2 and 3.", impact = "Higher values make armed servants hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
  }
}
