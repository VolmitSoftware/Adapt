package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * TragOul leading Rift, third ability: when Will of Pain drains an attacker, the creature held in your Ender Taglock
 * pearl is drained too, wherever it is within range.
 */
public final class RiftDrained extends PairAbility<RiftDrained.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final double RIFT_SIDE = 0.9D;
  private static final DataKey<String> TAGGED = DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING);

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final TragoulDrain drain = new TragoulDrain(this, (PlayerRef player, double healed) -> {
  });

  public RiftDrained(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"));
    requires(TragoulHealing.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || OverflowHeal.drain(player) <= 0D) {
      return;
    }
    LivingRef attacker = OverflowHeal.attacker(e, player);
    LivingRef tagged = attacker == null ? null : tagged(player, getActiveLevel(player));
    if (tagged == null || tagged.uuid().equals(attacker.uuid())) {
      return;
    }
    boolean farmed = Mutations.farmed(player, tagged);
    if (window.open(player.uuid())) {
      if (!farmed) {
        drain.drain(player, tagged, OverflowHeal.drain(player));
      }
      return;
    }
    fire(player, tagged, tagged.location(), farmed);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef tagged = use.target();
    if (tagged == null || !drain.drain(player, tagged, OverflowHeal.drain(player))) {
      return Outcome.MISSED;
    }
    Loc body = tagged.location().add(0D, tagged.height() / 2D, 0D);
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    Loc rift = player.location().add(-look.z() * RIFT_SIDE, 1.2D, look.x() * RIFT_SIDE);
    TragoulCues.play(this, body, TragOulDeclarations.CUE_RIFT_DRAIN, TragoulCues.toward(body, rift).build(),
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 10, 0.4D));
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    drain.stop();
    window.clear();
    super.unregister();
  }

  /** The living creature a Taglock pearl the player carries holds, when it is in range. */
  private @Nullable LivingRef tagged(PlayerRef player, int level) {
    double range = byLevel(getConfig().rangeByLevel, level);
    for (ItemRef item : player.inventory().contents()) {
      if (item == null || item.isEmpty() || !ENDER_PEARL.equals(item.type())) {
        continue;
      }
      UUID id = parse(item.data().get(TAGGED));
      EntityRef entity = id == null ? null : AdaptApi.platform().host().entity(id);
      if (entity instanceof LivingRef living && living.isValid() && !living.isDead()
          && living.world().equals(player.world()) && living.location().distanceSquared(player.location()) <= range * range) {
        return living;
      }
    }
    return null;
  }

  private static @Nullable UUID parse(@Nullable String raw) {
    if (raw == null || raw.length() != 36) {
      return null;
    }
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException invalid) {
      return null;
    }
  }

  @ConfigDescription("Will of Pain also drains the creature in your Ender Taglock pearl, out to a range.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks away the tagged creature can be and still be drained, at levels 1, 2 and 3.", impact = "Higher values drain it from farther off.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Ticks after a drain in which further drains play no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
