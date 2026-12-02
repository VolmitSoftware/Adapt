package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Brewing leading Unarmed, first ability: drinking your own brew coats your fists for the next bare-hand hits. */
public final class KnuckleTonic extends PairAbility<KnuckleTonic.Config> {
  public static final Id FISTS = LayerLook.declare(Id.adapt("brewing/knuckle_tonic"), LayerLook.pips(0x7FD37A));
  private final Map<UUID, CoatedRim.Coating> fists = new ConcurrentHashMap<>();

  public KnuckleTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().effectMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || fists.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e);
    CoatedRim.Coating coating = combat == null || (combat.mainHand() != null && !combat.mainHand().isEmpty()) ? null : fists.get(combat.attacker().uuid());
    if (coating == null) {
      return;
    }
    for (EffectInstance effect : coating.effects()) {
      Brews.give(combat.target(), effect);
    }
    if (coating.blocks() <= 1) {
      if (fists.remove(combat.attacker().uuid(), coating)) {
        LayerPort.current().hide(combat.attacker(), FISTS);
      }
    } else {
      fists.put(combat.attacker().uuid(), new CoatedRim.Coating(coating.effects(), coating.blocks() - 1));
    }
    cue(combat.target().location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.KNUCKLE_SPARKS), FxPriority.COMBAT, FxKind.AESTHETIC, combat.attacker(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.WITCH, 6, 0.3D, 0.4D, 0.3D, 0D, 0D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    wipe(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    wipe(e.player());
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      wipe(player);
    }
  }

  private void wipe(PlayerRef player) {
    if (fists.remove(player.uuid()) != null) {
      LayerPort.current().hide(player, FISTS);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().effectMillisByLevel, use.level()) / 50L);
    List<EffectInstance> coat = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (!Brews.instant(effect.type()) && !effect.isInfinite()) {
        coat.add(Brews.withDuration(effect, Math.min(ticks, effect.durationTicks())));
      }
    }
    if (coat.isEmpty()) {
      return Outcome.MISSED;
    }
    fists.put(use.player().uuid(), new CoatedRim.Coating(List.copyOf(coat), byLevel(getConfig().hitsByLevel, use.level())));
    if (LayerPort.current().available()) {
      LayerPort.current().show(use.player(), LayerSpec.of(FISTS).value(byLevel(getConfig().hitsByLevel, use.level())));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking your own brew coats your fists, so your next bare-hand hits pass its effect on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare-hand hits one drink coats at levels 1, 2 and 3.", impact = "Higher values coat more punches.")
    int[] hitsByLevel = {3, 4, 6};
    @ConfigDoc(value = "How long each hit's effect lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep targets affected longer.")
    long[] effectMillisByLevel = {3_000L, 4_000L, 5_000L};
  }
}
