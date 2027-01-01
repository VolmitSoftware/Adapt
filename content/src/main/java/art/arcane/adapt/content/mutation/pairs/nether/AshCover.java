package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Nether leading Stealth, third ability: surviving a ghast fireball throws up ash, and ghasts and blazes lose sight of you. */
public final class AshCover extends PairAbility<AshCover.Config> {
  private static final Rgb ASH = new Rgb(90, 85, 80);
  private static final Set<Id> SHOOTERS = Set.of(Id.minecraft("ghast"), Id.minecraft("blaze"));
  private final Map<UUID, Long> covered = new ConcurrentHashMap<>();

  public AshCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().coverMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && NetherKit.ghastFireball(e.damager()) && !player.isDead()
        && player.health() > e.finalDamage() && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !SHOOTERS.contains(e.entity().type())) {
      return;
    }
    Long until = covered.get(player.uuid());
    if (until != null && until >= System.currentTimeMillis()) {
      e.setCancelled(true);
    } else if (player.isSneaking() && getActiveLevel(player) > 0 && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    covered.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().coverMillisByLevel, use.level());
    covered.put(player.uuid(), System.currentTimeMillis() + millis);
    double reach = getConfig().loseSightRange;
    for (EntityRef nearby : player.world().nearbyEntities(player.location().position(), reach, reach, reach)) {
      if (nearby instanceof MobRef mob && SHOOTERS.contains(mob.type()) && mob.target() != null
          && mob.target().uuid().equals(player.uuid())) {
        LoseTarget.drop(mob);
      }
    }
    if (NetherKit.smoke(this, player.location().add(0D, 1D, 0D), NetherDeclarations.Cues.ASH_CLOUD, ASH,
        getConfig().cloudRadius, (int) (millis / 50L), player).isPresent()) {
      return Outcome.lasting(player, (int) (millis / 50L));
    }
    fx(player.location().add(0D, 0.42D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player)
        .burst(Particles.SMOKE, 3, 0.31D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.19F, 0.7F);
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  @ConfigDescription("Stay crouched when a ghast or blaze spots you to disappear in a cloud of ash. Surviving a ghast fireball also hides you from both.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long ghasts and blazes lose sight of you, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values hide you longer.")
    long[] coverMillisByLevel = {4000L, 6000L, 8000L};
    @ConfigDoc(value = "How far away ghasts and blazes already after you drop you, in blocks.", impact = "Higher values shake off shooters further away.")
    double loseSightRange = 48D;
    @ConfigDoc(value = "Radius of the ash cloud in blocks, where the cloud is a real volume that blocks sight.", impact = "Higher values hide you in a wider cloud.")
    double cloudRadius = 3D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
