package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Herbalism, second ability: a Shadow Decoy left on farmland stands longer and, for as long as it
 * stands, pulses growth on the crops around it as Growth Aura does.
 */
public final class ScarecrowDecoy extends PairAbility<ScarecrowDecoy.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");

  private final DecoyWatch watch = new DecoyWatch();
  private Subscription decoyKey = Subscription.NONE;

  public ScarecrowDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lifetimeByLevel, level), 2) + "x", 1);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    spotted(e.player());
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::spotted);
  }

  private void spotted(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && onFarmland(decoy)) {
      fire(player, null, decoy.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double factor = byLevel(getConfig().lifetimeByLevel, use.level());
    EntityRef decoy = DecoyTime.lengthen(player, factor);
    if (decoy == null) {
      return Outcome.MISSED;
    }
    watch.spawned(player);
    StealthKit.pose(decoy, DecoySpec.Pose.SCARECROW);
    int ticks = (int) Math.round(DecoyTime.ticks(player) * factor);
    int radius = byLevel(getConfig().radiusByLevel, use.level());
    BlockRef center = decoy.world().blockAt(decoy.location());
    pulse(player, decoy, center, radius, Math.max(1, ticks / getConfig().pulseTicks));
    return Outcome.lasting(decoy, ticks);
  }

  private void pulse(PlayerRef player, EntityRef decoy, BlockRef center, int radius, int left) {
    if (left <= 0 || !decoy.isValid()) {
      return;
    }
    grow(center, radius);
    cue(center.center(), FxCue.of(StealthDeclarations.cue("scarecrow_pulse")), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.VILLAGER_HAPPY, 4, radius * 0.5D));
    AdaptApi.scheduler().runAt(center.location(), () -> pulse(player, decoy, center, radius, left - 1),
        getConfig().pulseTicks);
  }

  private void grow(BlockRef center, int radius) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        for (int y = -1; y <= 1; y++) {
          BlockRef crop = center.relative(x, y, z);
          if (FARMLAND.equals(crop.relative(0, -1, 0).type()) && !crop.isAir()
              && random.nextDouble() < getConfig().growChance) {
            crop.applyBoneMeal(BlockFace.UP);
          }
        }
      }
    }
  }

  private static boolean onFarmland(EntityRef decoy) {
    BlockRef feet = decoy.world().blockAt(decoy.location());
    return FARMLAND.equals(feet.type()) || FARMLAND.equals(feet.relative(0, -1, 0).type());
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    watch.clear();
    super.unregister();
  }

  @ConfigDescription("A decoy left on farmland stands longer and grows the crops around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Phantom Decoy's lifetime the decoy stands on farmland, at levels 1, 2 and 3.", impact = "Higher values keep it up longer.")
    double[] lifetimeByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Radius in blocks of the growth pulses at levels 1, 2 and 3.", impact = "Higher values grow more crops.")
    int[] radiusByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks between two growth pulses.", impact = "Lower values grow crops faster.")
    int pulseTicks = 20;
    @ConfigDoc(value = "Chance that each crop in range grows one stage on a pulse.", impact = "Higher values grow crops faster.")
    double growChance = 0.2D;
  }
}
