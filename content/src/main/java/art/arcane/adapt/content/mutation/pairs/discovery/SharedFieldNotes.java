package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Golemancy, first ability: a bound golem's hit on a species you have studied gains your banked bonus
 * against it several times over, from level 2 golems take that bonus less from those species, and natural golem kills
 * bank toward your notes.
 */
public final class SharedFieldNotes extends PairAbility<SharedFieldNotes.Config> {
  static final Id CUE = Id.adapt("discovery/shared_field_notes");

  public SharedFieldNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(share(level), 0) + "x", 1);
    statLore(v, level >= getConfig().guardLevel ? "+" : "-", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim)) {
      return;
    }
    GolemHandle striker = victim instanceof PlayerRef ? null : PairGolems.of(e.damager());
    if (striker != null) {
      strike(striker, victim, e);
      return;
    }
    GolemHandle guarded = victim instanceof PlayerRef ? null : PairGolems.of(victim);
    if (guarded != null) {
      guard(guarded, e);
    }
  }

  private void strike(GolemHandle golem, LivingRef victim, EntityDamageByEntityEvent e) {
    PlayerRef owner = owner(golem);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0 || !usable() || TargetRules.isAlly(owner, victim)) {
      return;
    }
    double bonus = SpeciesBank.bonus(owner, victim.type()) * share(level);
    if (bonus <= 0D) {
      return;
    }
    e.setDamage(e.damage() + bonus);
    Loc at = FxAnchors.contact(victim, golem.entity().location());
    FxArgs args = FxArgs.builder().number("bonus", bonus).vector("from", golem.entity().location().position()).build();
    cue(at, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
      fx.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.2D, 0.02D);
      fx.dustBurst(SkillMaterial.GOLEMANCY_IRON, 3, 0.25D, 0.7F);
      fx.sound(Sounds.BLOCK_ANVIL_LAND, 0.15F, 1.7F);
      GolemFx.part(this, owner, at, PackLook.CRACK, SkillMaterial.GOLEMANCY_IRON, 0.6D, 6);
    });
  }

  private void guard(GolemHandle golem, EntityDamageByEntityEvent e) {
    PlayerRef owner = owner(golem);
    int level = owner == null ? 0 : getActiveLevel(owner);
    EntityRef damager = e.damager() instanceof ProjectileRef projectile && projectile.shooter() != null ? projectile.shooter() : e.damager();
    if (level < getConfig().guardLevel || !usable() || !(damager instanceof LivingRef source) || source instanceof PlayerRef) {
      return;
    }
    double bonus = SpeciesBank.bonus(owner, source.type()) * getConfig().guardShare;
    if (bonus > 0D) {
      e.setDamage(Math.max(0D, e.damage() - bonus));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (e.platformCancelled() || victim instanceof PlayerRef) {
      return;
    }
    GolemHandle golem = PairGolems.of(e.causingEntity() != null ? e.causingEntity() : e.directDamager());
    PlayerRef owner = golem == null ? null : owner(golem);
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, victim, victim.location(), Mutations.farmed(owner, victim), victim.type());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id species = context(Id.class);
    if (species == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean bounty = use.level() >= getConfig().bountyFromLevel;
    AdaptApi.scheduler().runEntity(player, () -> {
      if (bounty) {
        PairFinds.creditKill(player, species, use.center());
      } else {
        bank(player, species);
      }
    });
    return Outcome.QUIET;
  }

  /** Banks one kill of {@code species} toward the notes without the first kill bounty. */
  private void bank(PlayerRef player, Id species) {
    ExplorersLuck luck = owned(ExplorersLuck.ID, ExplorersLuck.class);
    int luckLevel = luck == null ? 0 : luck.getActiveLevel(player);
    if (luckLevel > 0) {
      PlayerProfile data = getPlayer(player);
      SpeciesNotes.countKill(data, species);
      SpeciesNotes.record(data, species, getConfig().bankPerKill, luck.getSpeciesCap(luckLevel));
      return;
    }
    DiscoveryFieldNotes notes = owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (notes != null) {
      notes.observe(player, species);
    }
  }

  private static @Nullable PlayerRef owner(GolemHandle golem) {
    PlayerRef player = golem.owner() == null ? null : AdaptApi.platform().host().player(golem.owner());
    return player != null && player.isOnline() ? player : null;
  }

  double share(int level) {
    return Math.max(1D, byLevel(getConfig().shareByLevel, level));
  }

  @ConfigDescription("Your golems' hits gain several times your Field Notes bonus against studied species, resist them, and bank their kills.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times your banked bonus a golem's hit adds against that species, at levels 1, 2 and 3.", impact = "Higher values make golems hit studied species harder.")
    double[] shareByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "The level from which golems take your banked bonus less damage from that species.", impact = "Lower values give golems the guard sooner.")
    int guardLevel = 2;
    @ConfigDoc(value = "Share of your banked bonus a golem takes off a hit from that species.", impact = "Higher values make golems tougher against studied species.")
    double guardShare = 1D;
    @ConfigDoc(value = "The level from which a golem's first kill of a species pays you its bounty.", impact = "Lower values pay the bounty sooner.")
    int bountyFromLevel = 2;
    @ConfigDoc(value = "Bonus a golem kill banks below the bounty level when Explorer's Luck holds your notes.", impact = "Higher values bank species faster.")
    double bankPerKill = 0.25D;
  }
}
