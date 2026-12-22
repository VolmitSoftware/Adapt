package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.discovery.StructureEntries;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.api.AdaptApi;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Discovery, second ability: inside a generated structure with a sword in hand your sword hits deal more
 * damage and creatures hurt you less. Only the world's generated structure bounds count, never blocks a player placed.
 */
public final class Delver extends PairAbility<Delver.Config> {
  private static final long TICK_MILLIS = 50L;

  /** The first entry into a structure, carried into {@link #run} as the context. */
  private record Entry(GeneratedStructure structure) {
  }

  private record Check(boolean inside, long at) {
  }

  private final Map<UUID, Check> checks = playerState();
  private final Map<UUID, Map<String, Long>> seen = playerState();
  private final StructureEntries entries = new StructureEntries(seen);

  public Delver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mossy_stone_bricks"));
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().guardByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> refresh(player));
      }
    }
  }

  private void refresh(PlayerRef player) {
    boolean active = getActiveLevel(player) > 0 && SwordsKit.isSword(player.inventory().mainHand()) && inside(player, true);
    if (HudStatus.capable(player.uuid())) {
      if (active) {
        HudStatus.toggle(player.uuid(), this, true);
      } else {
        HudStatus.clear(player.uuid(), this, HudGlyph.TOGGLE);
      }
    }
    if (!active) {
      return;
    }
    GeneratedStructure entered = entries.entered(player, DuelHelpers.now(), getConfig().revisitMillis);
    if (entered != null) {
      fire(player, null, player.location(), false, new Entry(entered));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && inside(combat.attacker(), false)) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().damageByLevel, combat.level())));
    }
    if (e.entity() instanceof PlayerRef defender && DuelHelpers.attacker(e) instanceof LivingRef source
        && !(source instanceof PlayerRef)) {
      int level = getActiveLevel(defender);
      if (level > 0 && SwordsKit.isSword(defender.inventory().mainHand()) && inside(defender, false)) {
        e.setDamage(e.damage() * (1D - byLevel(getConfig().guardByLevel, level)));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(Entry.class) == null) {
      return Outcome.MISSED;
    }
    cue(use.player().location().add(0D, 0.1D, 0D), FxCue.of(SwordsPairCues.DELVER), FxPriority.TRANSITION, FxKind.AESTHETIC,
        use.player(), (FxEmitter emitter) -> emitter
            .only(use.player())
            .particle(Particles.GLOW, 6, 0.4D, 0.1D, 0.4D, 0.05D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.4F, 1.2F));
    return Outcome.QUIET;
  }

  /** Whether the player stands inside a generated structure; read again once the check interval has passed. */
  private boolean inside(PlayerRef player, boolean fresh) {
    long now = DuelHelpers.now();
    Check last = checks.get(player.uuid());
    if (!fresh && last != null && now - last.at() < getConfig().checkTicks * TICK_MILLIS) {
      return last.inside();
    }
    boolean inside = inStructure(player.location());
    checks.put(player.uuid(), new Check(inside, now));
    return inside;
  }

  /** Whether {@code at} stands inside the bounds of a structure that generated around its chunk. */
  static boolean inStructure(Loc at) {
    WorldRef world = at.world();
    if (world == null) {
      return false;
    }
    Vec3 position = at.position();
    for (GeneratedStructure structure : world.structuresAt(at.chunkX(), at.chunkZ())) {
      if (structure.bounds().contains(position)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Inside a generated structure your sword hits deal more damage and creatures hurt you less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword damage added inside a structure at levels 1, 2 and 3, as a share.", impact = "Higher values make structure fights end sooner.")
    double[] damageByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Damage from creatures removed inside a structure at levels 1, 2 and 3, as a share.", impact = "Higher values make structures safer to fight in.")
    double[] guardByLevel = {0.12D, 0.18D, 0.25D};
    @ConfigDoc(value = "Ticks a structure check is reused before the lookup runs again for the same player.", impact = "Higher values cost less and react later to leaving a structure.")
    int checkTicks = 20;
    @ConfigDoc(value = "Milliseconds away from a structure before entering it again shows the entry cue.", impact = "Lower values replay the entry cue more often.")
    long revisitMillis = 600_000L;
  }
}
