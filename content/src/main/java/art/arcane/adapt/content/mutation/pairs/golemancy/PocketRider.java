package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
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
    requires(KineticsMassShift.ID);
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
        LayerPort.current().hide(golem, GolemancyDeclarations.LAYER_SEAT);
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
        MotionLedger.port().revoke(player, GolemancyDeclarations.KERNEL_POCKET_RIDER);
        AdaptApi.scheduler().runEntity(golem, () -> {
          golem.removeModifier(Attributes.MOVEMENT_SPEED, MODIFIER);
          LayerPort.current().hide(golem, GolemancyDeclarations.LAYER_SEAT);
        });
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
    double share = byLevel(getConfig().speedByLevel, use.level());
    golem.setTransientModifier(Attributes.MOVEMENT_SPEED, new AttributeMod(MODIFIER, share, AttributeOperation.ADD_MULTIPLIED_TOTAL));
    steer(player, golem, use.level(), share);
    return Outcome.INSTANT;
  }

  /** The rider steers the golem on their own client from a seat on its back, where predicted motion runs. */
  private void steer(PlayerRef player, MobRef golem, int level, double share) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return;
    }
    LayerPort.current().show(golem, LayerSpec.of(GolemancyDeclarations.LAYER_SEAT));
    motion.grant(player, GolemancyDeclarations.KERNEL_POCKET_RIDER, new MotionTuning(level,
        Map.of("speed", getConfig().steerSpeed * (1D + share), "hop", getConfig().hop)));
  }

  /** Whether the player is shrunk into Mass Shift's Pocket form. */
  private boolean pocket(PlayerRef player) {
    return player.hasAttribute(Attributes.SCALE) && player.attributeValue(Attributes.SCALE) <= getConfig().pocketScale;
  }

  @ConfigDescription("In Mass Shift's Pocket form you can ride your copper golem, which moves faster with you aboard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra speed share your copper golem gets with you aboard at levels 1, 2 and 3.", impact = "Higher values carry you faster.")
    double[] speedByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Largest size at which you count as in Pocket form, as your scale.", impact = "Higher values let larger forms ride.")
    double pocketScale = 0.75D;
    @ConfigDoc(value = "Walking speed of the golem you steer, in blocks per tick before its speed share.", impact = "Higher values steer faster.")
    double steerSpeed = 0.2D;
    @ConfigDoc(value = "Upward speed of the golem's hop when you press the rider key.", impact = "Higher values hop taller steps.")
    double hop = 0.42D;
  }
}
