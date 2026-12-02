package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Unarmed leading Discovery, first ability: punching stone sounds out the rock behind it, and chests, spawners and open
 * caves there glow for you as Keen Eye outlines them.
 */
public final class KnockingFist extends PairAbility<KnockingFist.Config> {
  private static final Rgb SONAR_TINT = new Rgb(232, 196, 92);
  private static final Set<String> STONE = Set.of("stone", "deepslate", "cobbled_deepslate", "andesite", "diorite",
      "granite", "tuff");

  public KnockingFist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (!e.isCancelled() && !ItemKinds.isItem(player.inventory().mainHand()) && getActiveLevel(player) > 0
        && block.type().isMinecraft() && STONE.contains(block.type().path())) {
      fire(player, null, block.center(), false, block);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef punched = context(BlockRef.class);
    PlayerRef player = use.player();
    if (punched == null) {
      return Outcome.MISSED;
    }
    List<Loc> found = sound(punched, player.eyeLocation().direction().normalize(),
        byLevel(getConfig().depthByLevel, use.level()));
    for (Loc spot : found) {
      if (MarkPort.current().box("unarmed/knocking_fist", spot.blockX() + "," + spot.blockY() + "," + spot.blockZ(), player,
          Loc.of(spot.world(), new Vec3(spot.blockX(), spot.blockY(), spot.blockZ())), new Vec3(1D, 1D, 1D),
          MarkStyle.outline(SONAR_TINT).seenThroughWalls(), getConfig().glowPulses * 20)) {
        continue;
      }
      for (int pulse = 0; pulse < getConfig().glowPulses; pulse++) {
        AdaptApi.scheduler().runAt(spot, () -> fx(spot, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player)
            .particle(Particles.END_ROD, 6, 0.3D, 0.3D, 0.3D, 0D, 0D), pulse * 20L);
      }
    }
    cue(punched.center(), FxCue.of(UnarmedDeclarations.cue("sonar")), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .sound(found.isEmpty() ? Sounds.BLOCK_STONE_HIT : Sounds.BLOCK_NOTE_BLOCK_BASEDRUM, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  /** Chests, spawners and the first open pocket along {@code look} behind {@code face}, up to {@code depth} blocks. */
  List<Loc> sound(BlockRef face, Vec3 look, double depth) {
    List<Loc> found = new ArrayList<>();
    boolean cave = false;
    Loc start = face.center();
    for (int step = 1; step <= depth && found.size() < getConfig().maxFinds; step++) {
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
          Loc at = start.add(look.multiply(step)).add(dx, dy, 0D);
          BlockRef block = at.world().blockAt(at);
          if (KeenEyeScan.isTarget(block.type())) {
            found.add(block.center());
          } else if (!cave && block.isAir() && dx == 0 && dy == 0) {
            cave = true;
            found.add(block.center());
          }
        }
      }
    }
    return found;
  }

  @ConfigDescription("Punching stone sounds out the rock behind it, and chests, spawners and caves there glow for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks behind the punched face the knock reaches at levels 1, 2 and 3.", impact = "Higher values sound deeper.")
    double[] depthByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Seconds a find glows.", impact = "Higher values keep the outline longer.")
    int glowPulses = 3;
    @ConfigDoc(value = "Most finds one knock shows.", impact = "Higher values show more at once.")
    int maxFinds = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
