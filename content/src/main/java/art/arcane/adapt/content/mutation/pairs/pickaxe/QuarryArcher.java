package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Ranged, third ability: arrows shot standing on stone carry a bonus per Stone Skin stack. */
public final class QuarryArcher extends PairAbility<QuarryArcher.Config> {
  private static final int MAX_TRACKED = 256;
  private final Map<UUID, Integer> arrows = new ConcurrentHashMap<>();

  public QuarryArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(PickaxeSignals.STONE_SKIN);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damagePerStackByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef shot)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, shot)
        || getActiveLevel(player) <= 0 || !onStone(player)) {
      return;
    }
    int stacks = PickaxeSignals.stoneSkinStacks(player);
    if (stacks > 0) {
      if (arrows.size() >= MAX_TRACKED) {
        arrows.clear();
      }
      arrows.put(shot.uuid(), stacks);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (e.isCancelled() || damager == null || !(e.causingEntity() instanceof PlayerRef player)) {
      return;
    }
    Integer stacks = arrows.remove(damager.uuid());
    if (stacks != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false, new Shot(e, stacks));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = context(Shot.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    double bonus = shot.stacks() * byLevel(getConfig().damagePerStackByLevel, use.level());
    shot.event().setDamage(shot.event().damage() * (1D + bonus));
    cue(shot.event().entity().location().add(0, 1, 0), new FxCue(PickaxesDeclarations.CUE_KNUCKLE_BURST,
            FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 6, 0, 0.2D, 0, 0.2D, 0.1D));
    return Outcome.INSTANT;
  }

  static boolean onStone(PlayerRef player) {
    Loc feet = player.location();
    Id below = player.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ()).type();
    return PickaxeSignals.boreStone(below);
  }

  record Shot(EntityDamageByEntityEvent event, int stacks) {
  }

  @ConfigDescription("Arrows shot standing on stone carry extra damage for each Stone Skin stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra arrow damage per Stone Skin stack at levels 1, 2 and 3.", impact = "Higher values make mine archery hit harder.")
    double[] damagePerStackByLevel = {0.03D, 0.04D, 0.05D};
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
  }
}
