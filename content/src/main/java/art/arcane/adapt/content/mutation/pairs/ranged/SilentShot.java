package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Stealth, first ability: an arrow loosed while hidden, as Silent Step hides you, hits with part of
 * Assassinate's multiplier and gives nothing away: for a moment neither the target nor the mobs around it turn on you.
 */
public final class SilentShot extends PairAbility<SilentShot.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final int QUIET_LIMIT = 256;
  private final Map<Quiet, Long> quiet = new ConcurrentHashMap<>();

  public SilentShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_wool"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().multiplierShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0 || !hidden(player)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    Long until = quiet.get(new Quiet(player.uuid(), e.entity().uuid()));
    if (until != null && AdaptApi.clock().tick() <= until) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().multiplierShareByLevel, use.level());
    e.setDamage(e.damage() * (1D + ((getConfig().assassinateMultiplier - 1D) * share)));
    long now = AdaptApi.clock().tick();
    if (quiet.size() > QUIET_LIMIT) {
      quiet.values().removeIf((Long until) -> until < now);
    }
    long until = now + getConfig().quietTicks;
    quiet.put(new Quiet(use.player().uuid(), target.uuid()), until);
    Loc at = target.location();
    double radius = getConfig().quietRadius;
    int hushed = 0;
    for (EntityRef near : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (hushed >= getConfig().maxHushed) {
        break;
      }
      if (near instanceof LivingRef && !near.uuid().equals(use.player().uuid())) {
        quiet.put(new Quiet(use.player().uuid(), near.uuid()), until);
        hushed++;
      }
    }
    cue(target, FxCue.of(RangedPairCues.SILENT_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.only(use.player()).burst(Particles.SMOKE, 1, 0.07D));
    return Outcome.INSTANT;
  }

  private static boolean hidden(PlayerRef player) {
    if (player.isInvisible() || player.hasEffect(INVISIBILITY)) {
      return true;
    }
    Skill<?> stealth = AdaptApi.content().skill(Id.adapt("stealth")).orElse(null);
    StealthCore core = stealth == null ? null : StealthCore.of(stealth);
    return core != null && core.isCurrentlyUndetected(player);
  }

  private record Quiet(UUID player, UUID mob) {
  }

  @ConfigDescription("Arrows loosed while hidden hit with part of Assassinate's multiplier and give nothing away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of Assassinate's multiplier a hidden arrow gets at levels 1, 2 and 3.", impact = "Higher values make hidden shots hit harder.")
    double[] multiplierShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Assassinate's multiplier the share applies to.", impact = "Higher values make every hidden shot hit harder.")
    double assassinateMultiplier = 2D;
    @ConfigDoc(value = "Ticks the target and the mobs around it cannot turn on you.", impact = "Higher values keep you hidden longer after the shot.")
    int quietTicks = 60;
    @ConfigDoc(value = "Blocks around the target whose mobs stay quiet too.", impact = "Higher values hush a wider crowd.")
    double quietRadius = 12D;
    @ConfigDoc(value = "Most mobs around the target hushed by one shot.", impact = "Higher values hush more of a crowd.")
    int maxHushed = 16;
  }
}
