package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Discovery, third ability: an Hourglass Guard save makes every mob nearby glow through walls, and
 * while they glow your hits on the one that nearly killed you carry your Field Notes bonus twice.
 */
public final class SecondLook extends GuardSave<SecondLook.Config> {
  private static final Id CUE = Id.adapt("chronos/second_look");

  private static final Id GLOWING = Id.minecraft("glowing");
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public SecondLook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().radius, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().glowMillisByLevel, level), 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().glowMillisByLevel, use.level());
    int ticks = (int) (millis / 50L);
    Loc center = player.location();
    double radius = getConfig().radius;
    int left = getConfig().maxMobs;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (left <= 0) {
        break;
      }
      if (entity instanceof LivingRef living && !(entity instanceof PlayerRef)
          && living.location().distanceSquared(center) <= radius * radius) {
        left--;
        if (!ChronosFidelity.outline(player, "second-look-" + living.uuid(), living,
            living.equals(use.target()) ? ChronosFidelity.CHRONO : ChronosFidelity.ICE, ticks)) {
          AdaptApi.scheduler().runEntity(living, () -> living.addEffect(EffectInstance.of(GLOWING, ticks, 0)
              .withAmbient(true).withParticles(false).withIcon(false)));
        }
      }
    }
    LivingRef attacker = use.target();
    if (attacker != null && !(attacker instanceof PlayerRef)) {
      marks.put(player.uuid(), new Mark(attacker.uuid(), System.currentTimeMillis() + millis));
    }
    cue(center.add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter cueFx) ->
        ChronosCues.marksRig(this, center, FxKind.AESTHETIC, player, 1.6D, 2.6D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    Mark mark = attacker == null ? null : marks.get(attacker.uuid());
    if (mark == null || !mark.target().equals(victim.uuid())) {
      return;
    }
    if (mark.until() < System.currentTimeMillis()) {
      marks.remove(attacker.uuid(), mark);
      return;
    }
    PlayerProfile profile = AdaptApi.players().find(attacker).orElse(null);
    if (!speciesDamage(attacker) || profile == null) {
      return;
    }
    double bonus = SpeciesNotes.bankedBonus(profile, victim.type(), Double.MAX_VALUE);
    if (bonus > 0D) {
      e.setDamage(e.damage() + bonus);
    }
  }

  /** Field Notes, or Explorer's Luck which fuses it once Discovery is mutated, adds banked species damage. */
  private static boolean speciesDamage(PlayerRef player) {
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (notes != null && notes.isEnabled() && notes.getActiveLevel(player) > 0) {
      return true;
    }
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    return luck != null && luck.isEnabled() && luck.getActiveLevel(player) > 0;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  private record Mark(UUID target, long until) {
  }

  @ConfigDescription("An Hourglass Guard save lights up the mobs around you, and the one that hit you takes your Field Notes bonus twice.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius in blocks of mobs made to glow.", impact = "Higher values reveal mobs farther away.")
    double radius = 12D;
    @ConfigDoc(value = "Most mobs one save lights up.", impact = "Higher values reveal more mobs but cost more work.")
    int maxMobs = 32;
    @ConfigDoc(value = "How long the mobs glow and the attacker stays marked at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the readout longer.")
    long[] glowMillisByLevel = {5000L, 7000L, 10000L};
  }
}
