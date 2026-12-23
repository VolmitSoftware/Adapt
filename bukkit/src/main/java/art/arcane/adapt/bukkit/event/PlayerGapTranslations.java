package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerBedEnterEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketEmptyEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketFillEvent;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.platform.event.player.PlayerCommandEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemMendEvent;
import art.arcane.adapt.platform.event.player.PlayerPortalEvent;
import art.arcane.adapt.platform.event.player.PlayerPreLoginEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.event.player.PlayerRiptideEvent;
import art.arcane.adapt.platform.event.player.PlayerShearEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerVelocityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.util.Vector;

import java.util.List;

import static art.arcane.adapt.bukkit.event.BukkitEventMaps.block;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.entity;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.player;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.vec;
import static art.arcane.adapt.bukkit.event.BukkitTranslations.cancel;

final class PlayerGapTranslations {
  private PlayerGapTranslations() {
  }

  static List<Translation<?>> all() {
    return List.of(CHAT, PRE_LOGIN, ANIMATION, BED_ENTER, BUCKET_EMPTY, SHEAR, VELOCITY, ITEM_BREAK,
        RECIPE_BOOK, EXHAUSTION, RIPTIDE, BUCKET_FILL, ITEM_MEND, PORTAL, COMMAND, BUCKET_ENTITY);
  }

  @SuppressWarnings("deprecation")
  static final Translation<org.bukkit.event.player.AsyncPlayerChatEvent> CHAT = BukkitTranslations.simple(
      org.bukkit.event.player.AsyncPlayerChatEvent.class, PlayerChatEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerChatEvent core = new PlayerChatEvent(player(event.getPlayer()), event.getMessage(), event.isAsynchronous());
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<AsyncPlayerPreLoginEvent> PRE_LOGIN = BukkitTranslations.simple(
      AsyncPlayerPreLoginEvent.class, PlayerPreLoginEvent.class,
      (event, poster) -> poster.post(new PlayerPreLoginEvent(event.getUniqueId(), event.getName(),
          event.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED)));

  static final Translation<org.bukkit.event.player.PlayerAnimationEvent> ANIMATION = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerAnimationEvent.class, PlayerAnimationEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerAnimationEvent core = new PlayerAnimationEvent(player(event.getPlayer()),
            GapEventMaps.animation(event.getAnimationType()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.player.PlayerBedEnterEvent> BED_ENTER = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerBedEnterEvent.class, PlayerBedEnterEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerBedEnterEvent core = new PlayerBedEnterEvent(player(event.getPlayer()), block(event.getBed()),
            GapEventMaps.bedResult(event.getBedEnterResult()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.player.PlayerBucketEmptyEvent> BUCKET_EMPTY = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerBucketEmptyEvent.class, PlayerBucketEmptyEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerBucketEmptyEvent core = new PlayerBucketEmptyEvent(player(event.getPlayer()), block(event.getBlock()),
            BukkitRefs.id(event.getBucket()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.player.PlayerShearEntityEvent> SHEAR = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerShearEntityEvent.class, PlayerShearEntityEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        Hand hand = BukkitEventMaps.hand(event.getHand());
        PlayerShearEntityEvent core = new PlayerShearEntityEvent(player(event.getPlayer()), entity(event.getEntity()),
            GapEventMaps.itemOrEmpty(event.getItem()), hand == null ? Hand.MAIN_HAND : hand);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.player.PlayerVelocityEvent> VELOCITY = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerVelocityEvent.class, PlayerVelocityEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        Vec3 velocity = vec(event.getVelocity());
        PlayerVelocityEvent core = new PlayerVelocityEvent(player(event.getPlayer()), velocity);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
        if (!core.velocity().equals(velocity)) {
          event.setVelocity(new Vector(core.velocity().x(), core.velocity().y(), core.velocity().z()));
        }
      });

  static final Translation<org.bukkit.event.player.PlayerItemBreakEvent> ITEM_BREAK = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerItemBreakEvent.class, PlayerItemBreakEvent.class,
      (event, poster) -> poster.post(new PlayerItemBreakEvent(player(event.getPlayer()),
          GapEventMaps.itemOrEmpty(event.getBrokenItem()))));

  @SuppressWarnings("removal")
  static final Translation<org.bukkit.event.player.PlayerRecipeBookClickEvent> RECIPE_BOOK = new Translation<>(
      org.bukkit.event.player.PlayerRecipeBookClickEvent.class, List.of(PlayerRecipeBookClickEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.player.PlayerRecipeBookClickEvent event) {
      return PlayerRecipeBookClickEvent.class;
    }

    @Override
    public void bridge(org.bukkit.event.player.PlayerRecipeBookClickEvent event, Poster poster) {
      poster.post(new PlayerRecipeBookClickEvent(player(event.getPlayer()), GapEventMaps.key(event.getRecipe()), event.isShiftClick()));
    }
  };

  static final Translation<org.bukkit.event.entity.EntityExhaustionEvent> EXHAUSTION = new Translation<>(
      org.bukkit.event.entity.EntityExhaustionEvent.class, List.of(EntityExhaustionEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntityExhaustionEvent event) {
      return event.getEntity() instanceof Player ? EntityExhaustionEvent.class : null;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntityExhaustionEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      float exhaustion = event.getExhaustion();
      EntityExhaustionEvent core = new EntityExhaustionEvent(player((Player) event.getEntity()),
          GapEventMaps.exhaustionReason(event.getExhaustionReason()), exhaustion);
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
      if (core.exhaustion() != exhaustion) {
        event.setExhaustion(core.exhaustion());
      }
    }
  };

  /** Spigot's riptide event is not cancellable, so its own type cannot be asked. */
  private static boolean cancelled(Event event) {
    return event instanceof Cancellable cancellable && cancellable.isCancelled();
  }

  static final Translation<org.bukkit.event.player.PlayerRiptideEvent> RIPTIDE = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerRiptideEvent.class, PlayerRiptideEvent.class, (event, poster) -> {
        if (cancelled(event)) {
          return;
        }
        Vector velocity = event.getVelocity();
        poster.post(new PlayerRiptideEvent(player(event.getPlayer()), GapEventMaps.itemOrEmpty(event.getItem()),
            velocity == null ? vec(event.getPlayer().getVelocity()) : vec(velocity)));
      });

  static final Translation<org.bukkit.event.player.PlayerBucketFillEvent> BUCKET_FILL = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerBucketFillEvent.class, PlayerBucketFillEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerBucketFillEvent core = new PlayerBucketFillEvent(player(event.getPlayer()), block(event.getBlockClicked()),
            filledWith(event.getItemStack() == null ? null : event.getItemStack().getType(), event.getBlockClicked().getType()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  /** What a filled bucket holds: the bucket item's name without "_bucket", else the source block. */
  static Id filledWith(Material filled, Material source) {
    if (filled != null && filled.getKey().getKey().endsWith("_bucket")) {
      String key = filled.getKey().getKey();
      return new Id(filled.getKey().getNamespace(), key.substring(0, key.length() - "_bucket".length()));
    }
    return BukkitRefs.id(source);
  }

  static final Translation<org.bukkit.event.player.PlayerItemMendEvent> ITEM_MEND = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerItemMendEvent.class, PlayerItemMendEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        int repair = event.getRepairAmount();
        PlayerItemMendEvent core = new PlayerItemMendEvent(player(event.getPlayer()), GapEventMaps.itemOrEmpty(event.getItem()),
            repair);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
        if (core.repair() != repair) {
          event.setRepairAmount(core.repair());
        }
      });

  static final Translation<org.bukkit.event.player.PlayerPortalEvent> PORTAL = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerPortalEvent.class, PlayerPortalEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        Location target = event.getTo();
        Loc to = target == null || target.getWorld() == null ? null : BukkitRefs.loc(target);
        PlayerPortalEvent core = new PlayerPortalEvent(player(event.getPlayer()), BukkitRefs.loc(event.getFrom()), to);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
        if (core.to() != null && !core.to().equals(to)) {
          event.setTo(BukkitRefs.location(core.to()));
        }
      });

  static final Translation<org.bukkit.event.player.PlayerCommandPreprocessEvent> COMMAND = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerCommandPreprocessEvent.class, PlayerCommandEvent.class, (event, poster) -> {
        if (event.isCancelled()) {
          return;
        }
        String message = event.getMessage();
        poster.post(new PlayerCommandEvent(player(event.getPlayer()), message.startsWith("/") ? message.substring(1) : message));
      });

  static final Translation<org.bukkit.event.player.PlayerBucketEntityEvent> BUCKET_ENTITY = BukkitTranslations.simple(
      org.bukkit.event.player.PlayerBucketEntityEvent.class, PlayerBucketEntityEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        PlayerBucketEntityEvent core = new PlayerBucketEntityEvent(player(event.getPlayer()), entity(event.getEntity()),
            GapEventMaps.itemOrEmpty(event.getOriginalBucket()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });
}
