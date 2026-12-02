package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Taming, third ability: a cat you own near you while you fish brings a catch of its own now and then. */
public final class ShipsCat extends PairAbility<ShipsCat.Config> {
  private static final Id CAT = Id.minecraft("cat");

  public ShipsCat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().radius, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0) {
      return;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().radius)) {
      if (CAT.equals(nearby.type()) && player.uuid().equals(nearby.tameOwner())) {
        fire(player, null, nearby.location(), false, nearby);
        return;
      }
    }
  }

  private static final Id CARRIED = LayerLook.declare(Id.adapt("seaborne/carried_catch"), LayerLook.item(LayerLook.Anchor.MOUTH));
  private static final int CARRY_TICKS = 60;

  @Override
  public Outcome run(BlockUse use) {
    LivingRef cat = context(LivingRef.class);
    if (cat == null) {
      return Outcome.MISSED;
    }
    Id fish = ThreadLocalRandom.current().nextDouble() < 0.6D ? Id.minecraft("cod") : Id.minecraft("salmon");
    if (LayerPort.current().available() && cat instanceof MobRef walker) {
      ItemRef carried = SeaborneKit.item(fish, 1);
      LayerPort.current().show(cat, LayerSpec.of(CARRIED).item(carried).forTicks(CARRY_TICKS));
      walker.pathTo(use.player().location(), 1.1D);
      AdaptApi.scheduler().runEntity(cat, () -> {
        LayerPort.current().hide(cat, CARRIED);
        cat.world().dropItemNaturally(cat.location().position(), carried);
      }, CARRY_TICKS);
      return Outcome.INSTANT;
    }
    cat.world().dropItemNaturally(cat.location().position(), SeaborneKit.item(fish, 1));
    cue(cat.location().add(0D, 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.CAT_GIFT, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 2, 0D, 0.3D, 0D, 0.3D, 0D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.5F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A cat you own near you while you fish brings you a catch of its own now and then.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your cat must be while you fish, in blocks.", impact = "Higher values let cats help from farther.")
    double radius = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{600_000L, 420_000L, 300_000L};
    }
  }
}
