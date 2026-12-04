package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Taming, third ability: kills your pets make count toward your Field Notes, so the first kill
 * bounty and the damage bank fill while your wolves do the work.
 */
public final class PackNotes extends PairAbility<PackNotes.Config> {
  public PackNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (e.platformCancelled() || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef owner = petOwner(e.causingEntity() != null ? e.causingEntity() : e.directDamager());
    if (owner != null && (e.killer() == null || e.killer().uuid().equals(owner.uuid())) && getActiveLevel(owner) > 0) {
      fire(owner, victim, victim.location(), Mutations.farmed(owner, victim), victim.type());
    }
  }

  /** The online owner of the pet that killed, directly or with a projectile; null for anything else. */
  static @Nullable PlayerRef petOwner(@Nullable EntityRef killer) {
    EntityRef damager = killer;
    if (damager instanceof ProjectileRef projectile) {
      damager = projectile.shooter();
    }
    UUID owner = damager == null ? null : damager.tameOwner();
    if (owner == null || !TamePets.isOwnedPet(damager, owner)) {
      return null;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    return player != null && player.isOnline() ? player : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Id species = context(Id.class);
    if (species == null || ThreadLocalRandom.current().nextDouble() >= share(use.level())) {
      return Outcome.MISSED;
    }
    PairFinds.creditKill(use.player(), species, use.center());
    cue(use.center(), FxCue.of(DiscoveryDeclarations.CUE_PAW_PRINT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter ignored) -> {
        });
    return Outcome.INSTANT;
  }

  double share(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().shareByLevel, level)));
  }

  @ConfigDescription("Kills your pets make count toward your Field Notes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a pet kill counts as yours at levels 1, 2 and 3, so on average its share of a kill.", impact = "Higher values credit more pet kills.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
