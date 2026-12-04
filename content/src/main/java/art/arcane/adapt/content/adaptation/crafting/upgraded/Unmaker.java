package art.arcane.adapt.content.adaptation.crafting.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.Compaction;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Deconstruction, Ore Reconstruction and Compactor fused: break items and blocks into parts, recraft ores, and compact
 * full stacks by sneaking and swapping hands anywhere, with no Crafting Table in sight.
 */
public class Unmaker extends SkillUpgrade<Unmaker.Config> {
  public static final Id ID = Id.adapt("crafting/upgrade/unmaker");

  private final Compaction compaction = new Compaction(this);
  private Subscription compactKey = Subscription.NONE;
  private final Cooldowns cooldowns = cooldowns();

  public Unmaker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, CraftingCompactor.MATERIALS, CraftingCompactor.BATCH, CraftingCompactor.RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    grantedLore(v, level);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    compactKey = BindingRoute.on(this, CraftingDeclarations.BIND_COMPACT, (PlayerRef p) -> pressed(p, false));
  }

  @Override
  public void unregister() {
    compactKey.cancel();
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerSwapHandItemsEvent e) {
    if (!BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_COMPACT)) {
      return;
    }
    if (pressed(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean pressed(PlayerRef p, boolean gesture) {
    if ((gesture && !p.isSneaking()) || p.hasOpenContainer()) {
      return false;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    if (!cooldowns.isReady(p.uuid(), getCooldownMillis(level))) {
      return refused(p, gesture, CraftingRefusals.NOT_READY);
    }

    int blocks = compaction.compact(p);
    if (blocks <= 0) {
      return refused(p, gesture, CraftingRefusals.NOTHING_TO_COMPACT);
    }
    long cooldown = getCooldownMillis(level);
    cooldowns.mark(p.uuid(), cooldown);
    HudStatus.cooldown(p, this, cooldown);
    addStat(p, "crafting.unmaker.blocks-compacted", blocks);
    cue(p, MutationCue.WORK);
    cue(p.location().add(0, 1, 0), new FxCue(CraftingDeclarations.CUE_COMPACT, FxArgs.builder().integer("blocks", blocks)
            .vector("direction", p.location().direction()).flag("hand", true).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, Math.min(12, 3 + blocks), 0, 0.2D, 0, 0.25D, 0.15D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
    return true;
  }

  /** A refused press of the Compact key fizzles and says why; the shared sneak + swap gesture stays silent and passes through. */
  private boolean refused(PlayerRef p, boolean gesture, String reasonKey) {
    if (gesture) {
      return false;
    }
    HudStatus.show(p, this, Text.key(reasonKey));
    FxPresets.failFizzle(this, p);
    return true;
  }

  long getCooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("Break items and blocks into parts, recraft ores, and compact full stacks anywhere.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Time between compactions before level scaling, in milliseconds.", impact = "Higher values make compacting slower to repeat.")
    long cooldownMillisBase = 4000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels compact more often.")
    long cooldownMillisPerLevel = 1000;
  }
}
