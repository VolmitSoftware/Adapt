package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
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
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Brewing leading Unarmed, first ability: drinking your own brew coats your fists for the next bare-hand hits. */
public final class KnuckleTonic extends PairAbility<KnuckleTonic.Config> {
  public static final Id FISTS = LayerLook.declare(Id.adapt("brewing/knuckle_tonic"), LayerLook.pips(0x7FD37A));
  private final Map<UUID, Coat> fists = new ConcurrentHashMap<>();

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
    Coat coating = combat == null || (combat.mainHand() != null && !combat.mainHand().isEmpty()) ? null : fists.get(combat.attacker().uuid());
    if (coating == null) {
      return;
    }
    for (EffectInstance effect : coating.effects()) {
      Brews.give(combat.target(), effect);
    }
    PlayerRef attacker = combat.attacker();
    if (coating.hits() <= 1) {
      if (fists.remove(attacker.uuid(), coating)) {
        FidelityKit.hide(attacker, FISTS);
      }
    } else {
      Coat left = new Coat(coating.effects(), coating.hits() - 1, coating.color());
      fists.put(attacker.uuid(), left);
      FidelityKit.privateLayer(attacker, FISTS, attacker, left.color(), left.hits(), 0);
    }
    Loc from = attacker.location();
    Loc contact = FxAnchors.contact(combat.target(), from);
    FxArgs args = FxArgs.builder().color("color", coating.color()).vector("from", from.position()).build();
    cue(contact, new FxCue(BrewingDeclarations.Cues.KNUCKLE_SPARKS, args), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter fallback) -> fallback.particle(BrewFx.swirl(coating.color()), 6, 0D, 0D, 0D, 0.15D, 0.08D)
            .particle(Particles.POOF, 3, 0D, 0D, 0D, 0.1D, 0.02D));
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
      FidelityKit.hide(player, FISTS);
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
    Coat coating = new Coat(List.copyOf(coat), byLevel(getConfig().hitsByLevel, use.level()), BrewFx.color(e.item()));
    fists.put(use.player().uuid(), coating);
    FidelityKit.privateLayer(use.player(), FISTS, use.player(), coating.color(), coating.hits(), 0);
    return Outcome.INSTANT;
  }

  /** The brew on a player's fists: what each hit passes on, how many hits are left and the brew's colour. */
  private record Coat(List<EffectInstance> effects, int hits, Rgb color) {
  }

  @ConfigDescription("Drinking your own brew coats your fists, so your next bare-hand hits pass its effect on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare-hand hits one drink coats at levels 1, 2 and 3.", impact = "Higher values coat more punches.")
    int[] hitsByLevel = {5, 8, 12};
    @ConfigDoc(value = "How long each hit's effect lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep targets affected longer.")
    long[] effectMillisByLevel = {4000L, 6000L, 8000L};
  }
}
