package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Discovery, first ability: once you have killed enough of a species (counted by Field Notes), every
 * sword hit on it is a critical hit without a jump, and from level 2 it ignores part of their armor.
 */
public final class LearnedWeakness extends PairAbility<LearnedWeakness.Config> {
  /** A sword hit on a known species, carried into {@link #run} as the context. */
  private record Known(EntityDamageByEntityEvent event, Id species) {
  }

  private final Map<UUID, Flash> flashed = playerState();

  public LearnedWeakness(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().knownKillsByLevel, level), 0), 1);
    statLore(v, Format.pc(level >= getConfig().armorIgnoreFromLevel ? getConfig().armorIgnore : 0D, 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !known(combat.attacker(), combat.target(), combat.level())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, new Known(e, combat.target().type()));
  }

  /** Whether the player has counted at least the level's kills of the target's species; players are never known. */
  private boolean known(PlayerRef player, LivingRef target, int level) {
    return !(target instanceof PlayerRef)
        && DiscoveryFieldNotes.kills(player, target.type()) >= byLevel(getConfig().knownKillsByLevel, level);
  }

  @Override
  public Outcome run(BlockUse use) {
    Known known = context(Known.class);
    LivingRef target = use.target();
    if (known == null || target == null) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent e = known.event();
    PlayerRef player = use.player();
    if (!CritMarks.isCritical(e)) {
      e.setDamage(e.damage() * getConfig().critMultiplier);
      CritMarks.mark(e);
    }
    boolean pierced = use.level() >= getConfig().armorIgnoreFromLevel;
    if (pierced) {
      e.setDamage(e.damage() * DuelHelpers.pierceMultiplier(target, e.damage(), getConfig().armorIgnore));
    }
    announce(player, known.species());
    FxArgs args = FxArgs.builder().flag("pierce", pierced).build();
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(SwordsPairCues.LEARNED_WEAKNESS, args),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.ENCHANT, 6, 0.2D, 0.3D, 0.2D, 0.4D, 0D)
            .particle(Particles.CRIT, 4, 0.2D, 0.2D, 0.2D, 0.3D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  /** Names the species in the player's action bar the first time in each fight. */
  private void announce(PlayerRef player, Id species) {
    long now = DuelHelpers.now();
    Flash last = flashed.get(player.uuid());
    boolean fresh = last == null || !last.species().equals(species) || now - last.at() > getConfig().fightGapMillis;
    flashed.put(player.uuid(), new Flash(species, now));
    if (fresh) {
      HudStatus.show(player, Format.capitalizeWords(species.path().replace('_', ' ')));
    }
  }

  private record Flash(Id species, long at) {
  }

  @ConfigDescription("Every sword hit on a species you have killed enough of is a critical hit, and later levels ignore part of its armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Counted kills of a species before it is known, at levels 1, 2 and 3.", impact = "Lower values make species known sooner.")
    int[] knownKillsByLevel = {20, 12, 6};
    @ConfigDoc(value = "Damage multiplier of a hit made critical here, as vanilla's 1.5.", impact = "Higher values make known species take more damage.")
    double critMultiplier = 1.5D;
    @ConfigDoc(value = "First level at which hits on a known species ignore part of its armor.", impact = "Lower values grant the armor pierce earlier.")
    int armorIgnoreFromLevel = 2;
    @ConfigDoc(value = "Share of a known species' armor ignored from that level.", impact = "Higher values make armored species take more damage.")
    double armorIgnore = 0.25D;
    @ConfigDoc(value = "Milliseconds without a hit on the species after which its name shows again.", impact = "Lower values show the name more often.")
    long fightGapMillis = 10_000L;
  }
}
