package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Stealth, third ability: eating a golden carrot or glow berries while sneaking turns you invisible
 * at once, and mobs lose you while it lasts.
 */
public final class NightSnack extends PairAbility<NightSnack.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Set<Id> SNACKS = Set.of(Id.minecraft("golden_carrot"), Id.minecraft("glow_berries"));
  private final Map<UUID, Long> hiddenUntil = new ConcurrentHashMap<>();

  public NightSnack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hiddenMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (player.isSneaking() && SNACKS.contains(e.item().type()) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player)) {
      return;
    }
    Long until = hiddenUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until > System.currentTimeMillis()) {
      e.setCancelled(true);
    } else {
      hiddenUntil.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hiddenUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long hidden = byLevel(getConfig().hiddenMillisByLevel, use.level());
    int ticks = (int) (hidden / 50L);
    player.addEffect(EffectInstance.of(Declarations.registered() ? AdaptIds.Effects.VEIL : INVISIBILITY,
        ticks, 0).withParticles(false));
    hiddenUntil.put(player.uuid(), System.currentTimeMillis() + hidden);
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/night_snack"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.SMOKE, 10, 0.3D));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Eating a golden carrot or glow berries while sneaking makes you invisible at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay hidden at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you unseen longer.")
    long[] hiddenMillisByLevel = {3_000L, 5_000L, 8_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
