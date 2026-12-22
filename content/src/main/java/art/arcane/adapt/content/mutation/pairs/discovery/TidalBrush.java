package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Seaborne, second ability: a suspicious block brushed while you are wet yields as if you brushed
 * faster, and can give a nautilus shell or prismarine crystals.
 */
public final class TidalBrush extends PairAbility<TidalBrush.Config> {
  public TidalBrush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(speed(level), 1) + "x", 1);
    statLore(v, Format.pc(getConfig().seaFindChance, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    PlayerRef player = e.player();
    if (PairFinds.finishesBrush(e) && getActiveLevel(player) > 0 && SeaborneWet.isWet(player)) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    PlayerRef player = use.player();
    double extra = speed(use.level()) - 1D;
    int finds = (int) Math.floor(extra) + (random.nextDouble() < extra - Math.floor(extra) ? 1 : 0);
    for (int find = 0; find < finds; find++) {
      PairFinds.give(player, DiscoveryArchaeologist.rollReward(false));
    }
    boolean sea = random.nextDouble() < getConfig().seaFindChance;
    if (sea) {
      PairFinds.give(player, random.nextDouble() < getConfig().shellShare ? PairFinds.item("nautilus_shell", 1)
          : PairFinds.item("prismarine_crystals", 1 + random.nextInt(3)));
    }
    if (finds <= 0 && !sea) {
      return Outcome.MISSED;
    }
    Loc center = use.center();
    Vec3 face = PairFinds.face(center, player.eyeLocation());
    FxArgs.Builder args = FxArgs.builder().vector("face", face);
    if (face.y() > 0.5D) {
      args.vector("toward", PairFinds.toward(center, player.eyeLocation()));
    }
    cue(center, new FxCue(Id.adapt("discovery/tidal_brush"), args.build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          emitter.particle(Particles.BUBBLE_POP, 12, face.x() * 0.55D, face.y() * 0.55D, face.z() * 0.55D, 0.3D, 0D);
          emitter.particle(Particles.SPLASH, 4, face.x() * 0.55D, face.y() * 0.55D, face.z() * 0.55D, 0.3D, 0D);
        });
    return Outcome.INSTANT;
  }

  double speed(int level) {
    return Math.max(1D, byLevel(getConfig().speedByLevel, level));
  }

  @ConfigDescription("A suspicious block brushed while you are wet yields as if you brushed faster, with sea finds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Brushing speed at levels 1, 2 and 3; each whole step above 1 is one extra find and the rest is the chance of another.", impact = "Higher values give more finds per block.")
    double[] speedByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Chance a finished block also gives a sea find.", impact = "Higher values give sea finds more often.")
    double seaFindChance = 0.25D;
    @ConfigDoc(value = "Share of sea finds that are a nautilus shell rather than prismarine crystals.", impact = "Higher values give more shells.")
    double shellShare = 0.3D;
  }
}
