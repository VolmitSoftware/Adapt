package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/** Seaborne leading Stealth, second ability: a Hydro Jet leaves a Shadow Decoy where it started. */
public final class JetDecoy extends PairAbility<JetDecoy.Config> {
  public JetDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().decoyTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthShadowDecoy decoy = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (decoy == null || !decoy.isEnabled()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().decoyTicksByLevel, use.level());
    if (DecoyPort.current().available()) {
      PlayerRef player = use.player();
      Optional<Decoy> spawned = DecoyPort.current().spawn(player, player.location(), DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY)
          .lifetimeTicks(ticks)
          .mimicEquipment()
          .lureRadius(getConfig().radius, StealthShadowDecoy.lures(this, player))
          .build());
      if (spawned.isPresent()) {
        Fx.attach(this, spawned.get().entity(), FxCue.of(SeaborneDeclarations.Cues.JET_DECOY), FxKind.AESTHETIC, player);
        return Outcome.INSTANT;
      }
    }
    return decoy.spawnDecoy(this, use.player(), ticks, getConfig().radius,
        (PlayerRef ignored) -> {
        }) == null ? Outcome.MISSED : Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet leaves a Shadow Decoy where you started it, and what chased you turns on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the decoy lasts at levels 1, 2 and 3.", impact = "Higher values keep chasers busy longer.")
    int[] decoyTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Radius in blocks in which the decoy pulls mobs off you.", impact = "Higher values distract more of what chases you.")
    double radius = 12D;

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 20_000L, 15_000L};
    }
  }
}
