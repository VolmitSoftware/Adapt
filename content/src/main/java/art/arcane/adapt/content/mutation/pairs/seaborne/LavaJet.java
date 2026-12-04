package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneJet;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Nether, second ability: with Fire Resistance on you, Hydro Jet works in lava at reduced strength. */
public final class LavaJet extends PairAbility<LavaJet.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id LAVA = Id.minecraft("lava");

  public LavaJet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(SeaborneHydroJet.ID);
    SeaborneHydroJet.lavaScale((PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level > 0 && player.hasEffect(FIRE_RESISTANCE) && player.foodLevel() > 0
          ? byLevel(getConfig().shareByLevel, level) : 0D;
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (PredictedMotion.available() || !e.isSneaking() || !inLava(player) || getActiveLevel(player) <= 0 || !player.hasEffect(FIRE_RESISTANCE)
        || SeaborneKit.jetLevel(player) <= 0 || player.foodLevel() <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 direction = SeaborneJet.launch(player, getConfig().jetForce * byLevel(getConfig().shareByLevel, use.level()),
        getConfig().hungerCost);
    ElementLooks.scorch(this, player.location(), 0.3D, 1.3D, 12, FxKind.AESTHETIC, player);
    fx(player.location().add(0D, 0.5D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.LAVA, 3, 0D, 0D, 0D, 0.3D, 0D)
        .sound(
Sounds.BLOCK_LAVA_POP, 0.8F, 0.8F);
    return Outcome.INSTANT;
  }

  private static boolean inLava(PlayerRef player) {
    return player.isInLava() || LAVA.equals(player.world().blockAt(player.location()).type());
  }

  @ConfigDescription("With Fire Resistance on you, sneaking in lava jets you forward like Hydro Jet, at reduced strength.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Force of a full jet in lava, as Maelstrom's jet.", impact = "Higher values push lava jets farther.")
    double jetForce = 1.3D;
    @ConfigDoc(value = "Share of the jet's push in lava at levels 1, 2 and 3.", impact = "Higher values push lava jets farther.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Hunger exhaustion each lava jet costs.", impact = "Higher values make lava jets more tiring.")
    double hungerCost = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
