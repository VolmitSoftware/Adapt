package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.UUID;

/** Seaborne leading Golemancy, third ability: a golem of yours taking a hit beside you feeds your Tidal Ward. */
public final class WardWall extends PairAbility<WardWall.Config> {
  public WardWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(SeaborneTidalWard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().wardByLevel, level) / 2D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef golem) || !(e.damager() instanceof LivingRef attacker) || attacker instanceof PlayerRef) {
      return;
    }
    UUID ownerId = GolemancyRuntime.handle(golem).map(GolemHandle::owner).orElse(null);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0 || !SeaborneKit.wet(owner)
        || !golem.location().sameWorld(owner.location()) || golem.location().distance(owner.location()) > getConfig().reach
        || SeaborneKit.wardLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, golem.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (SeaborneKit.addWard(player, byLevel(getConfig().wardByLevel, use.level())) <= 0D) {
      return Outcome.MISSED;
    }
    AxeFidelity.cue(this, player, SeaborneDeclarations.Cues.SHELL_THICKEN, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, player,
        () -> {
          Looks.shellRig(this, player.location().add(0D, 1D, 0D), 0.8D, false, 12, new Rgb(92, 190, 230), FxKind.AESTHETIC,
              player);
          fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.5F, 1.4F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("When a golem of yours beside you takes a hit for you while you are wet, your Tidal Ward gains absorption, even during its pause.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption points added per intercepted hit at levels 1, 2 and 3; 2 points are a heart.", impact = "Higher values build the ward faster.")
    double[] wardByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Distance in blocks between you and the golem for the hit to count.", impact = "Higher values count golems farther away.")
    double reach = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
