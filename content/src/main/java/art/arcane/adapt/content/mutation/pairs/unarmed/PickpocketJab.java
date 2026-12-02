package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** Unarmed leading Stealth, first ability: a Disarm from an unseen hit can drop the item straight into your inventory. */
public final class PickpocketJab extends DisarmAbility<PickpocketJab.Config> {
  private final Map<UUID, Long> unseen = new ConcurrentHashMap<>();

  public PickpocketJab(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOW)
  public void spot(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      if (undetected(player, e.entity() instanceof LivingRef victim ? victim : null)) {
        unseen.put(player.uuid(), e.dispatchId());
      } else {
        unseen.remove(player.uuid());
      }
    }
  }

  /** Whether {@code victim} is a creature, not a player, that was not after {@code player} when the hit landed. */
  static boolean undetected(PlayerRef player, @Nullable LivingRef victim) {
    if (victim == null || victim instanceof PlayerRef) {
      return false;
    }
    LivingRef target = victim instanceof MobRef mob ? mob.target() : null;
    return target == null || !target.uuid().equals(player.uuid());
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (dropped != null && unseen.remove(player.uuid()) != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), dropped);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef dropped = context(ItemEntityRef.class);
    if (dropped == null || !dropped.isValid()
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int amount = dropped.item().amount();
    UnarmedFx.flyIn(dropped.item(), dropped.location(), player);
    List<ItemRef> left = player.inventory().addItem(dropped.item().copy());
    if (!left.isEmpty() && left.get(0).amount() >= amount) {
      return Outcome.MISSED;
    }
    if (left.isEmpty()) {
      dropped.remove();
    } else {
      dropped.setItem(left.get(0));
    }
    cue(player, FxCue.of(UnarmedDeclarations.cue("pickpocket")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Disarm from an unseen hit can drop the item straight into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the item goes to your inventory at levels 1, 2 and 3.", impact = "Higher values pocket more often.")
    double[] chanceByLevel = {0.25D, 0.5D, 1D};
  }
}
