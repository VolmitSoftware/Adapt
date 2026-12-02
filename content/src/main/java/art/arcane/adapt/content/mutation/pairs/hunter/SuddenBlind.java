package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Architect, first ability: when a mob hits you, a short wall of tinted glass rises between you and
 * fades after a few seconds. A kill of that mob while the wall stands counts as a clean trophy kill.
 */
public final class SuddenBlind extends PairAbility<SuddenBlind.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private final Map<UUID, Blind> blinds = playerState();

  public SuddenBlind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker
        && !(attacker instanceof PlayerRef) && !(e.damager() instanceof ProjectileRef) && getActiveLevel(player) > 0) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (attacker == null || !attacker.location().sameWorld(player.location())) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc to = attacker.location();
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    Loc middle = from.add(dx / 2D, 0D, dz / 2D);
    boolean alongZ = Math.abs(dx) > Math.abs(dz);
    int width = byLevel(getConfig().widthByLevel, use.level());
    int ticks = byLevel(getConfig().lastsTicksByLevel, use.level());
    if (Declarations.registered()) {
      if (!rise(player, middle, alongZ, width, ticks)) {
        return Outcome.MISSED;
      }
      blinds.put(player.uuid(), new Blind(attacker.uuid(), System.currentTimeMillis() + (ticks * 50L)));
      return Outcome.INSTANT;
    }
    List<BlockRef> wall = new ArrayList<>();
    for (int offset = -(width / 2); offset <= width / 2; offset++) {
      for (int up = 0; up < 2; up++) {
        Loc at = middle.add(alongZ ? 0D : offset, up, alongZ ? offset : 0D);
        BlockRef block = player.world().blockAt(at);
        if (block.isAir() && canBlockPlace(player, block.location())) {
          block.setType(TINTED_GLASS, false);
          wall.add(block);
        }
      }
    }
    if (wall.isEmpty()) {
      return Outcome.MISSED;
    }
    blinds.put(player.uuid(), new Blind(attacker.uuid(), System.currentTimeMillis() + (ticks * 50L)));
    AdaptApi.scheduler().runAt(middle, () -> {
      for (BlockRef block : wall) {
        if (TINTED_GLASS.equals(block.type())) {
          block.setType(Id.minecraft("air"), false);
        }
      }
    }, ticks);
    return Outcome.INSTANT;
  }

  /**
   * Raises the wall from the registered foundation family row by row from the ground; each block forms, holds,
   * flickers and fades on its own and leaves no drops.
   */
  private boolean rise(PlayerRef player, Loc middle, boolean alongZ, int width, int ticks) {
    boolean raised = false;
    for (int up = 0; up < 2; up++) {
      int delay = up * getConfig().rowDelayTicks;
      for (int offset = -(width / 2); offset <= width / 2; offset++) {
        BlockRef block = player.world().blockAt(middle.add(alongZ ? 0D : offset, up, alongZ ? offset : 0D));
        if (!block.isAir() || !canBlockPlace(player, block.location())) {
          continue;
        }
        raised = true;
        AdaptApi.scheduler().runAt(block.location(), () -> form(block, Math.max(4, ticks - delay)), Math.max(0, delay));
      }
    }
    return raised;
  }

  private static void form(BlockRef block, int ticks) {
    if (!block.isAir() || !ArchitectDeclarations.FOUNDATION.place(block, ticks)) {
      return;
    }
    ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, ArchitectDeclarations.FORMING);
    AdaptApi.scheduler().runAt(block.location(), () -> phase(block, ArchitectDeclarations.SOLID), Math.min(4, ticks));
    AdaptApi.scheduler().runAt(block.location(), () -> phase(block, ArchitectDeclarations.FLICKERING), Math.max(1, ticks - 20));
    AdaptApi.scheduler().runAt(block.location(), () -> phase(block, ArchitectDeclarations.FADING), Math.max(1, ticks - 5));
  }

  private static void phase(BlockRef block, int value) {
    ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, value);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Blind blind = killer == null ? null : blinds.get(killer.uuid());
    if (blind != null && blind.until() >= System.currentTimeMillis() && blind.attacker().equals(e.entity().uuid())
        && !HunterKit.cleanKill(e, killer) && !Mutations.farmed(killer, e.entity())) {
      blinds.remove(killer.uuid());
      HunterKit.trophyRoll(e, killer, 1D, 1D);
    }
  }

  private record Blind(UUID attacker, long until) {
  }

  @ConfigDescription("A mob's hit raises a short tinted glass wall between you; killing it meanwhile is a clean kill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3, in blocks.", impact = "Higher values block a wider view.")
    int[] widthByLevel = {1, 3, 3};
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the wall up longer.")
    int[] lastsTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Ticks between the rows of the wall rising where registered blocks exist.", impact = "Higher values raise the wall slower.")
    int rowDelayTicks = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
