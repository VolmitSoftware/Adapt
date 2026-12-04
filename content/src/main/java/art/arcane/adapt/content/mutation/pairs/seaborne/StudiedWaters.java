package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Seaborne leading Discovery, third ability: thrown tridents add more of the Field Notes bonus on water mobs. */
public final class StudiedWaters extends PairAbility<StudiedWaters.Config> {
  private static final Set<Id> WATER_MOBS = Set.of(Id.minecraft("drowned"), Id.minecraft("guardian"),
      Id.minecraft("elder_guardian"));

  public StudiedWaters(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef
        || !waterMob(target) || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    DiscoveryFieldNotes notes = owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    PlayerProfile profile = getPlayer(player);
    if (e == null || target == null || profile == null || SeaborneKit.level(player, notes) <= 0) {
      return Outcome.MISSED;
    }
    double banked = SpeciesNotes.bankedBonus(profile, target.type(), Double.MAX_VALUE);
    double extra = banked * Math.max(0D, byLevel(getConfig().multiplierByLevel, use.level()) - 1D);
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + extra);
    cue(target.location().add(0D, target.height() * 0.6D, 0D),
        new FxCue(SeaborneDeclarations.Cues.STUDY_GLYPH, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 10, 0D, 0D, 0D, 0.4D, 0.2D));
    return Outcome.INSTANT;
  }

  private static boolean waterMob(LivingRef target) {
    return WATER_MOBS.contains(target.type()) || target.has(EntityTrait.WATER_MOB) || target.has(EntityTrait.FISH);
  }

  @ConfigDescription("Thrown tridents add more of your Field Notes bonus against drowned, guardians and other water mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times your banked Field Notes bonus a thrown trident deals to water mobs at levels 1, 2 and 3.", impact = "Higher values make studied water mobs take more trident damage.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};
  }
}
