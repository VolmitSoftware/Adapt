package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.EnumSet;
import java.util.Set;

/**
 * Unarmed leading Excavation, third ability: the Earth you dig is armor. A hit of two or more damage cuts by a share
 * and spends one Earth for every two points it took off.
 */
public final class SodSkin extends PairAbility<SodSkin.Config> {
  static final Id CUE = UnarmedDeclarations.cue("sod_skin");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Set<DamageCause> UNSOFTENED = EnumSet.of(DamageCause.FALL, DamageCause.VOID, DamageCause.STARVATION,
      DamageCause.DROWNING, DamageCause.KILL, DamageCause.SUICIDE, DamageCause.WORLD_BORDER);

  public SodSkin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grass_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().absorbByLevel, level), 0), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && !UNSOFTENED.contains(e.cause())
        && e.finalDamage() >= getConfig().minDamage && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    double landing = e.finalDamage();
    double share = byLevel(c.absorbByLevel, use.level());
    double wanted = landing * share;
    int cost = Math.max(1, (int) Math.floor(wanted / c.damagePerEarth));
    int spent = EarthStore.spend(player, cost);
    if (spent <= 0) {
      return Outcome.MISSED;
    }
    double absorbed = spent < cost ? spent * c.damagePerEarth : wanted;
    e.setDamage(e.damage() * ((landing - absorbed) / landing));
    BlockRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    cue(player.location(), new FxCue(CUE, FxArgs.builder().number("absorbed", absorbed)
            .id("block", DIRT).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), 6, 0.3D, 0.6D, 0.3D, 0.05D, 0D)
            .sound(Id.minecraft("block.mud.hit"), 0.4F, 1.1F));
    return Outcome.QUIET;
  }

  @ConfigDescription("Hits on you spend stored Earth to land softer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a hit absorbed at levels 1, 2 and 3.", impact = "Higher values soften hits more.")
    double[] absorbByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Damage one Earth absorbs.", impact = "Higher values stretch the Earth further.")
    double damagePerEarth = 2D;
    @ConfigDoc(value = "Smallest hit, after armor, that spends Earth.", impact = "Lower values spend Earth on scratches.")
    double minDamage = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{500L, 500L, 500L};
    }
  }
}
