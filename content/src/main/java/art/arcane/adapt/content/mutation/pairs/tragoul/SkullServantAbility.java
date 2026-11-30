package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A servant raised with a wither skeleton skull in the off hand spends the skull and wears it, and its hits wither
 * what they strike. The servant keeps its skeleton body: the pack can only raise skeletons.
 */
abstract class SkullServantAbility<C extends PairAbility.Config> extends ServantRaiseAbility<C> {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Id WITHER = Id.minecraft("wither");
  private static final int MAX_TRACKED = 256;

  private final Map<UUID, Integer> crowned = new ConcurrentHashMap<>();

  protected SkullServantAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    return off != null && !off.isEmpty() && SKULL.equals(off.type());
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (servant == null || !servant.isValid() || off == null || off.isEmpty() || !SKULL.equals(off.type())) {
      return Outcome.MISSED;
    }
    if (player.gameMode() != GameMode.CREATIVE) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off.amount() <= 0 ? AdaptApi.platform().host().items().empty() : off);
    }
    servant.setEquipment(EquipmentSlot.HEAD, AdaptApi.platform().host().items().create(SKULL));
    servant.setEquipmentDropChance(EquipmentSlot.HEAD, 0F);
    if (crowned.size() >= MAX_TRACKED) {
      crowned.keySet().removeIf((UUID id) -> {
        EntityRef entity = AdaptApi.platform().host().entity(id);
        return entity == null || !entity.isValid() || entity.isDead();
      });
    }
    crowned.put(servant.uuid(), use.level());
    crown(servant, use.level());
    fx(servant.location().add(0, 1.6D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.SOUL_FIRE_FLAME, 10, 0.3D)
        .sound(Sounds.ENTITY_WITHER_SKELETON_HURT, 0.8F, 0.7F);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof MobRef servant) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Integer level = crowned.get(servant.uuid());
    int ticks = level == null ? 0 : witherTicks(level);
    if (ticks > 0 && !victim.isDead()) {
      victim.addEffect(EffectInstance.of(WITHER, ticks, 0));
    }
  }

  /** What else the crowned servant gains at {@code level}; nothing by default. */
  protected void crown(MobRef servant, int level) {
  }

  /** Ticks of Wither each hit of a crowned servant leaves at {@code level}; 0 for none. */
  protected abstract int witherTicks(int level);
}
