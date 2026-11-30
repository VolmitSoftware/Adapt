package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Kinetics, third ability: in Mass Shift's Pocket form you can ride your copper golem. It keeps
 * working and moves faster with you aboard.
 */
public final class PocketRider extends PairAbility<PocketRider.Config> {
  private static final Id MODIFIER = Id.adapt("pocket-rider");
  private final Map<UUID, MobRef> mounts = new ConcurrentHashMap<>();

  public PocketRider(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    for (MobRef golem : mounts.values()) {
      AdaptApi.scheduler().runEntity(golem, () -> {
        golem.removeModifier(Attributes.MOVEMENT_SPEED, MODIFIER);
        golem.eject();
      });
    }
    mounts.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || player.isSneaking() || !(e.clicked() instanceof MobRef golem)
        || getActiveLevel(player) <= 0 || !pocket(player)) {
      return;
    }
    GolemHandle handle = Golems.of(golem).orElse(null);
    if (handle == null || handle.body() != GolemBody.COPPER || !player.uuid().equals(handle.owner()) || !golem.passengers().isEmpty()) {
      return;
    }
    fire(player, golem, golem.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDismountEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      MobRef golem = mounts.remove(player.uuid());
      if (golem != null) {
        AdaptApi.scheduler().runEntity(golem, () -> golem.removeModifier(Attributes.MOVEMENT_SPEED, MODIFIER));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof MobRef golem) || !golem.addPassenger(player)) {
      return Outcome.MISSED;
    }
    mounts.put(player.uuid(), golem);
    golem.setTransientModifier(Attributes.MOVEMENT_SPEED,
        new AttributeMod(MODIFIER, byLevel(getConfig().speedByLevel, use.level()), AttributeOperation.ADD_MULTIPLIED_TOTAL));
    return Outcome.INSTANT;
  }

  /** Whether the player is shrunk into Mass Shift's Pocket form. */
  private boolean pocket(PlayerRef player) {
    return player.hasAttribute(Attributes.SCALE) && player.attributeValue(Attributes.SCALE) <= getConfig().pocketScale;
  }

  @ConfigDescription("In Mass Shift's Pocket form you can ride your copper golem, which moves faster with you aboard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra speed share your copper golem gets with you aboard at levels 1, 2 and 3.", impact = "Higher values carry you faster.")
    double[] speedByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Largest size at which you count as in Pocket form, as your scale.", impact = "Higher values let larger forms ride.")
    double pocketScale = 0.75D;
  }
}
