package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading TragOul, second ability: while you burn, the damage you deal heals you as Soul Siphon does, and more.
 * Mutating TragOul hands Soul Siphon over to Crimson Tide, so the ability siphons with Soul Siphon's numbers itself.
 */
public final class BurningSiphon extends PairAbility<BurningSiphon.Config> {
  private static final ParticleSpec BLOOD = Particles.dust(new Rgb(138, 30, 30), 1.0F);
  private static final Id DRIP_LAVA = Id.minecraft("block.pointed_dripstone.drip_lava");

  private final Map<UUID, Budget> budgets = new ConcurrentHashMap<>();

  public BurningSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraHealingByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(NetherKit.source(e.damager()) instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim.uuid().equals(player.uuid()) || victim.has(EntityTrait.ARMOR_STAND) || e.finalDamage() <= 0D
        || !NetherKit.kindled(player) || getActiveLevel(player) <= 0 || siphon() == null || !canDamageTarget(player, victim)) {
      return;
    }
    fire(player, victim, victim.location(), Mutations.farmed(player, victim), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    budgets.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    TragoulSoulSiphon siphon = siphon();
    if (e == null || siphon == null) {
      return Outcome.MISSED;
    }
    int siphonLevel = Math.max(1, siphon.getActiveLevel(player));
    double share = 1D + byLevel(getConfig().extraHealingByLevel, use.level());
    long now = System.currentTimeMillis();
    Budget budget = budgets.computeIfAbsent(player.uuid(), (UUID ignored) -> new Budget());
    if (now - budget.windowStart >= 1000L) {
      budget.windowStart = now;
      budget.healed = 0D;
    }
    double room = (siphon.getHealCapPerSecond(siphonLevel) * share) - budget.healed;
    double missing = player.maxHealth() - player.health();
    double heal = Math.min(Math.min(room, missing), e.finalDamage() * siphon.getHealPercent(siphonLevel) * share);
    if (heal <= 0D) {
      return Outcome.MISSED;
    }
    budget.healed += heal;
    player.setHealth(player.health() + heal);
    Loc wound = e.entity().location().add(0D, 1D, 0D);
    Vec3 chest = player.location().position().add(0D, 1D, 0D).subtract(wound.position());
    cue(wound, new FxCue(NetherDeclarations.Cues.FIRE_THREAD, FxArgs.builder()
            .entity("target", player.uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.FLAME, 4, 0.3D)
            .particle(BLOOD, 3, 0D, 0D, 0D, 0.2D, 0.0D)
            .particle(BLOOD, 2, chest.x(), chest.y(), chest.z(), 0.15D, 0.0D)
            .sound(Sounds.ENTITY_BLAZE_AMBIENT, 0.3F, 1.8F)
            .sound(DRIP_LAVA, 0.4F, 1.0F));
    return Outcome.INSTANT;
  }

  private static @Nullable TragoulSoulSiphon siphon() {
    TragoulSoulSiphon siphon = PairAbility.owned(TragoulSoulSiphon.ID, TragoulSoulSiphon.class);
    return siphon == null || !siphon.isEnabled() ? null : siphon;
  }

  private static final class Budget {
    private long windowStart;
    private double healed;
  }

  @ConfigDescription("Draw health from your attacks with Soul Siphon while in the Nether, under Fire Resistance or burning.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Healing on top of Soul Siphon's own while you burn, as a share of it, at levels 1, 2 and 3.", impact = "Higher values heal more in the fire.")
    double[] extraHealingByLevel = {0.1D, 0.2D, 0.3D};
  }
}
