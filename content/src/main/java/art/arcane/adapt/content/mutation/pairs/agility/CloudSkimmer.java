package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Brewing, second ability: sliding through a lingering cloud you threw soaks up its effects, and you
 * keep them for a few seconds after you leave it.
 */
public final class CloudSkimmer extends PairAbility<CloudSkimmer.Config> {
  private static final Id CUE = Id.adapt("agility/cloud_wake");
  private final Map<UUID, UUID> soaked = playerState();

  public CloudSkimmer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().keepTicksByLevel, level) * 50L, 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!(e.source() instanceof PlayerRef player)) {
      return;
    }
    boolean inside = false;
    for (LivingRef affected : e.affected()) {
      inside |= affected.uuid().equals(player.uuid());
    }
    if (!inside || !AgilityMoves.sliding(player) || e.cloud().uuid().equals(soaked.get(player.uuid()))
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    AreaEffectCloudApplyEvent e = context(AreaEffectCloudApplyEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    soaked.put(player.uuid(), e.cloud().uuid());
    int extra = (int) byLevel(getConfig().keepTicksByLevel, use.level());
    int kept = 0;
    for (EffectInstance effect : player.effects()) {
      if (!effect.isInfinite() && effect.durationTicks() <= getConfig().freshTicks) {
        player.addEffect(EffectInstance.of(effect.type(), effect.durationTicks() + extra, effect.amplifier()));
        kept++;
      }
    }
    if (kept == 0) {
      return Outcome.MISSED;
    }
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", -player.velocity().x()).number("dz", -player.velocity().z()).integer("kept", kept).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.WITCH, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sliding through your own lingering cloud soaks up its effects for a while longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the soaked effects last past the cloud at levels 1, 2 and 3.", impact = "Higher values carry the brew further.")
    long[] keepTicksByLevel = {120L, 160L, 200L};
    @ConfigDoc(value = "Longest an effect can be and still count as fresh from the cloud, in ticks.", impact = "Higher values stretch older effects too.")
    int freshTicks = 400;
  }
}
