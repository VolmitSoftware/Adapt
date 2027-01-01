package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Unarmed, third ability: if a mob hits you while you dig soft ground, your next bare-handed punch
 * on it throws a fistful of dirt in its face and blinds it.
 */
public final class FistfulOfDirt extends PairAbility<FistfulOfDirt.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final Map<UUID, Long> digging = new ConcurrentHashMap<>();
  private final Marks grudges = new Marks();

  public FistfulOfDirt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.protectionProbe() && !BonusBreaks.isActive(e.player()) && ExcavationBlocks.isShovelable(e.block().type())
        && getActiveLevel(e.player()) > 0) {
      digging.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker
        && !(attacker instanceof PlayerRef)
        && System.currentTimeMillis() - digging.getOrDefault(player.uuid(), 0L) <= getConfig().diggingMillis) {
      grudges.mark(player, attacker, 1D, getConfig().grudgeMillis);
      return;
    }
    PlayerRef puncher = Marks.meleeAttacker(e);
    if (puncher != null && getActiveLevel(puncher) > 0
        && !Double.isNaN(grudges.spend(e, (ItemRef item) -> item == null || item.isEmpty() || item.type().isAir()))) {
      fire(puncher, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    digging.remove(e.player().uuid());
    grudges.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(BLINDNESS, byLevel(getConfig().blindTicksByLevel, use.level()), 0)
        .withParticles(true));
    ExcavationFidelity.layer(target, "dirt_face", 0, null, byLevel(getConfig().blindTicksByLevel, use.level()));
    ExcavationFidelity.cue(this, target.location(), "dirt_smear", FxArgs.builder()
            .vector("direction", use.player().location().direction()).number("eye", target.height() * 0.85D).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.particle(Particles.ASH, 12, 0, target.height() * 0.85D + 0.1D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob that hits you while you dig gets a fistful of dirt in its face on your next punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blindness from the fistful at levels 1, 2 and 3, in ticks.", impact = "Higher values blind longer.")
    int[] blindTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Milliseconds after a dig that you still count as digging.", impact = "Higher values catch hits after longer pauses.")
    long diggingMillis = 3000L;
    @ConfigDoc(value = "Milliseconds the fistful waits for your punch.", impact = "Higher values give you longer to answer.")
    long grudgeMillis = 6000L;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4500L};
    }
  }
}
