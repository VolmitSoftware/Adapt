package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Architect, third ability: with Pen on send turned on, a whistle send at a mob raises a ring of
 * Skyhook's temporary tinted glass round it and the pets sent in with it, and the pets inside take less from it.
 */
public final class PackPen extends PairAbility<PackPen.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id MENU_KEY = Id.adapt("taming_architect_pack_pen");
  private static final int GROUND_ABOVE = 2;
  private static final int GROUND_BELOW = 3;

  private final MutationStore.PlayerSlot<Boolean> penOnSend = MutationStore.player(this, "pen", DataCodecs.BOOLEAN, 8);
  private final ArchitectTemporaryBlocks walls = new ArchitectTemporaryBlocks(this, "taming-pack-pen",
      List.of(TINTED_GLASS), this::cracked).breakable(true);
  /** Penned creature, then its pen. */
  private final Map<UUID, Pen> pens = new ConcurrentHashMap<>();
  private Subscription sendHook = Subscription.NONE;
  private Subscription menuHook = Subscription.NONE;

  public PackPen(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_pane"));
    requires(Skyhook.ID, OneMind.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageCutByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    walls.recoverLoadedChunks();
    sendHook = OneMind.onSend(this::sent);
    menuHook = OneMind.menuEntry(MENU_KEY, new OneMind.MenuContributor() {
      @Override
      public @Nullable MenuEntry petButton(PlayerRef p, LivingRef pet) {
        return null;
      }

      @Override
      public @Nullable MenuEntry toolbarButton(PlayerRef p) {
        return getActiveLevel(p) > 0 ? button(p) : null;
      }
    });
  }

  @Override
  public void unregister() {
    sendHook.cancel();
    menuHook.cancel();
    pens.clear();
    walls.clear();
    super.unregister();
  }

  boolean penOn(PlayerRef player) {
    return Boolean.TRUE.equals(penOnSend.get(player));
  }

  void setPenOn(PlayerRef player, boolean on) {
    penOnSend.set(player, on ? Boolean.TRUE : null);
    HudStatus.toggle(player.uuid(), this, on);
  }

  private MenuEntry button(PlayerRef p) {
    boolean on = penOn(p);
    return MenuEntry.of(Id.minecraft(on ? "glass_pane" : "gray_stained_glass_pane"))
        .name((on ? TextFormat.GREEN : TextFormat.GRAY) + Text.key(getLocalizationKey() + (on ? ".pen_on" : ".pen_off")).resolve(p))
        .role(MenuRole.SETTING)
        .hint(MenuHint.toggle(on))
        .on(ClickKind.LEFT, (MenuClick clicked) -> {
          setPenOn(p, !on);
          clicked.session().update(clicked.session().menu().toBuilder().set(clicked.slot(), button(p).button()).build());
        });
  }

  /** A whistle send: with the toggle on, the pen rises once the pets have had time to reach the target. */
  private void sent(PlayerRef owner, LivingRef target, List<MobRef> pets) {
    if (getActiveLevel(owner) <= 0 || !penOn(owner) || !pennable(owner, target) || !readyToFire(owner)) {
      return;
    }
    Send send = new Send(List.copyOf(pets));
    AdaptApi.scheduler().runEntity(owner, () -> {
      if (!target.isDead() && target.isValid() && target.location().sameWorld(owner.location())) {
        fire(owner, target, target.location(), false, send);
      }
    }, getConfig().delayTicks);
  }

  /** Mobs only: never a player, someone's pet, a named or bound creature, or a boss. */
  private boolean pennable(PlayerRef owner, LivingRef target) {
    return !(target instanceof PlayerRef) && !TargetRules.claimed(target) && !TargetRules.isBoss(target)
        && TargetRules.harmable(this, owner, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    Send send = context(Send.class);
    if (target == null || send == null || !pennable(player, target)) {
      return Outcome.MISSED;
    }
    Loc center = target.location();
    double radius = (target.width() / 2D) + getConfig().marginBlocks;
    List<BlockRef> columns = columns(center, radius);
    if (columns.isEmpty()) {
      return Outcome.MISSED;
    }
    int height = Math.max(1, Math.min(getConfig().heightBlocks, getConfig().maxBlocks / columns.size()));
    int life = byLevel(getConfig().lifeTicksByLevel, use.level());
    int raised = 0;
    for (int layer = 0; layer < height; layer++) {
      for (BlockRef base : columns) {
        if (raised >= getConfig().maxBlocks) {
          break;
        }
        BlockRef cell = base.relative(0, layer, 0);
        if (cell.isAir() && walls.raise(player, cell, life, TINTED_GLASS)) {
          raised++;
        }
      }
    }
    if (raised == 0) {
      return Outcome.MISSED;
    }
    Set<UUID> inside = ConcurrentHashMap.newKeySet();
    for (MobRef pet : send.pets()) {
      if (pet.isValid() && !pet.isDead() && flatDistance(pet.location(), center) < radius - 0.5D) {
        inside.add(pet.uuid());
      }
    }
    Pen pen = new Pen(player.uuid(), target.uuid(), center, radius, inside, byLevel(getConfig().damageCutByLevel, use.level()));
    pens.put(target.uuid(), pen);
    AdaptApi.scheduler().runAt(center, () -> pens.remove(target.uuid(), pen), life);
    turnAway(pen);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(center, new FxCue(TamingDeclarations.CUE_PACK_PEN, FxArgs.builder().text("kind", "rise").number("radius", radius)
            .integer("height", height).integer("blocks", raised).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.ring(Particles.WHITE_ASH, radius, Math.min(24, columns.size()), 0.1D)
            .chord(Sounds.BLOCK_GLASS_PLACE, 0.6F, 0.9F, Sounds.BLOCK_GLASS_PLACE, 0.5F, 1.2F));
    return Outcome.QUIET;
  }

  /** The base cell of each ring column: the first open cell standing on something solid near the target's feet. */
  private static List<BlockRef> columns(Loc center, double radius) {
    List<BlockRef> columns = new ArrayList<>();
    int reach = (int) Math.ceil(radius) + 1;
    int cx = center.blockX();
    int cz = center.blockZ();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        double distance = Math.hypot((cx + dx + 0.5D) - center.x(), (cz + dz + 0.5D) - center.z());
        if (Math.abs(distance - radius) >= 0.5D) {
          continue;
        }
        BlockRef base = ground(center, cx + dx, cz + dz);
        if (base != null) {
          columns.add(base);
        }
      }
    }
    columns.sort(Comparator.comparingDouble((BlockRef cell) -> Math.atan2(cell.z() + 0.5D - center.z(), cell.x() + 0.5D - center.x())));
    return columns;
  }

  private static @Nullable BlockRef ground(Loc center, int x, int z) {
    int feet = center.blockY();
    for (int y = feet + GROUND_ABOVE; y >= feet - GROUND_BELOW; y--) {
      BlockRef cell = center.world().blockAt(x, y, z);
      if (cell.isAir() && cell.relative(0, -1, 0).isSolid()) {
        return cell;
      }
    }
    return null;
  }

  /** Mobs outside the pen that were after a penned pet drop it. */
  private void turnAway(Pen pen) {
    double reach = pen.radius() + getConfig().retargetRadius;
    for (EntityRef entity : pen.center().world().nearbyEntities(pen.center().position(), reach, reach, reach)) {
      if (entity instanceof MobRef mob && !pen.holds(mob) && mob.target() != null && pen.pets().contains(mob.target().uuid())) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (pens.isEmpty() || e.target() == null || !(e.entity() instanceof LivingRef hunter)) {
      return;
    }
    for (Pen pen : pens.values()) {
      if (pen.pets().contains(e.target().uuid()) && !pen.holds(hunter)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (pens.isEmpty() || e.isCancelled()) {
      return;
    }
    Pen pen = pens.get(e.damager().uuid());
    if (pen == null && e.causingEntity() != null) {
      pen = pens.get(e.causingEntity().uuid());
    }
    if (pen != null && pen.pets().contains(e.entity().uuid())) {
      e.setDamage(e.damage() * (1D - pen.cut()));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    walls.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      walls.on(e);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    walls.on(e);
  }

  private void cracked(BlockRef block) {
    cue(block.location().add(0.5D, 0.5D, 0.5D), new FxCue(TamingDeclarations.CUE_PACK_PEN,
            FxArgs.builder().text("kind", "crack").build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, null,
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_GLASS_BREAK, 0.2F, 1.3F));
  }

  private static double flatDistance(Loc a, Loc b) {
    return Math.hypot(a.x() - b.x(), a.z() - b.z());
  }

  /** The pets one send carried in. */
  private record Send(List<MobRef> pets) {
  }

  private record Pen(UUID owner, UUID target, Loc center, double radius, Set<UUID> pets, double cut) {
    /** Whether {@code creature} stands inside the ring. */
    private boolean holds(EntityRef creature) {
      return creature.location().sameWorld(center) && flatDistance(creature.location(), center) < radius;
    }
  }

  @ConfigDescription("A whistle send at a mob raises a glass pen round it and the pets you sent, keeping the rest out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks between the target's hitbox and the ring.", impact = "Higher values give the fight more room.")
    double marginBlocks = 3D;
    @ConfigDoc(value = "Height of the ring in blocks.", impact = "Higher values stop jumping mobs.")
    int heightBlocks = 3;
    @ConfigDoc(value = "Ticks the pen stands, at levels 1, 2 and 3.", impact = "Higher values keep the target shut in longer.")
    int[] lifeTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Share of the penned target's damage your pets inside are spared, at levels 1, 2 and 3.", impact = "Higher values keep the pack alive longer.")
    double[] damageCutByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Most glass blocks one pen raises.", impact = "Higher values close bigger pens.")
    int maxBlocks = 64;
    @ConfigDoc(value = "Ticks after the send before the pen rises, so the pets reach the target.", impact = "Higher values let slower pets arrive.")
    int delayTicks = 30;
    @ConfigDoc(value = "Blocks past the ring in which mobs after a penned pet are turned away.", impact = "Higher values calm a wider crowd.")
    double retargetRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
