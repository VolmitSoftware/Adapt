package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Taming, second ability: while you sprint well into Slipstream's run, your pets nearby run at your
 * pace with Speed, so they keep up through a long run instead of falling behind.
 */
public final class RunningPack extends PairAbility<RunningPack.Config> {
  private static final Id CUE_PACK = Id.adapt("agility/running_pack");
  private static final Id LAYER_LINES = LayerLook.declare(Id.adapt("agility/pack_lines"), LayerLook.aura(0x9FE8FF));
  private static final Id SPEED = Id.minecraft("speed");
  private final Map<UUID, Long> pacedAt = playerState();

  public RunningPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_horse_armor"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedAmplifierByLevel, level) + 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().startShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = AgilityMoves.now();
    if (!player.isSprinting() || now - pacedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().paceTicks) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.runProgress(player) < byLevel(getConfig().startShareByLevel, level)) {
      return;
    }
    pacedAt.put(player.uuid(), now);
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = getConfig().radius;
    int paced = 0;
    for (EntityRef nearby : player.nearbyEntities(radius, radius / 2D, radius)) {
      if (nearby instanceof LivingRef pet && nearby.has(EntityTrait.TAMEABLE) && player.uuid().equals(nearby.tameOwner())) {
        pet.addEffect(EffectInstance.of(SPEED, (int) getConfig().paceTicks * 2,
            byLevel(getConfig().speedAmplifierByLevel, use.level())).withParticles(false));
        if (LayerPort.current().available()) {
          LayerPort.current().show(pet, LayerSpec.of(LAYER_LINES).forTicks((int) getConfig().paceTicks * 2));
        }
        if (paced++ == 0) {
          cue(pet, AgilityMoves.cue(CUE_PACK, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CLOUD, 2, 0.2D));
        }
      }
    }
    return paced > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Sprinting well into the run gives your nearby pets Speed to keep pace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed amplifier given to pets at levels 1, 2 and 3, 0 for Speed I.", impact = "Higher values let pets run faster.")
    int[] speedAmplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "Share of Slipstream's top run speed reached before pets keep pace, at levels 1, 2 and 3.", impact = "Lower values bring the pack along sooner.")
    double[] startShareByLevel = {0.7D, 0.5D, 0.3D};
    @ConfigDoc(value = "Radius in which pets keep pace, in blocks.", impact = "Higher values reach pets further behind.")
    double radius = 16D;
    @ConfigDoc(value = "Ticks between pace refreshes.", impact = "Lower values follow your run closer but cost more.")
    long paceTicks = 20L;
  }
}
