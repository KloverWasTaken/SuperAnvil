package me.superanvil;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAttributeModifiers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class SuperAnvil extends JavaPlugin implements Listener {

    private static final int FIRST = 11;
    private static final int SECOND = 13;
    private static final int RESULT = 15;

    private NamespacedKey itemKey;

    /** Marks our menu so vanilla anvils and chests are never affected. */
    private static final class Menu implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        itemKey = new NamespacedKey(this, "super_anvil");
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Player player : getServer().getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu menu) {
                returnInputs(player, menu.inventory);
                player.closeInventory();
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Run this in game.");
            return true;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.sendMessage(Component.text("You need to be in creative mode.", NamedTextColor.RED));
            return true;
        }
        player.getInventory().addItem(createItem());
        return true;
    }

    private ItemStack createItem() {
        ItemStack item = new ItemStack(Material.ANVIL);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Super Anvil", NamedTextColor.LIGHT_PURPLE));
        meta.lore(List.of(Component.text("Right-click to combine items", NamedTextColor.GRAY)));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isSuperAnvil(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_BLOCK) {
            Block block = event.getClickedBlock();
            // Sneaking with an item in hand still lets you build against it.
            if (block != null && isPlaced(block)
                    && !(event.getPlayer().isSneaking() && event.getItem() != null)) {
                event.setCancelled(true);
                if (event.getHand() == EquipmentSlot.HAND) open(event.getPlayer());
            }
        } else if (action == Action.RIGHT_CLICK_AIR && isSuperAnvil(event.getItem())) {
            event.setCancelled(true);
            open(event.getPlayer());
        }
    }

    // Placed Super Anvils are remembered in their chunk, so they survive restarts.
    private NamespacedKey blockKey(Block block) {
        return new NamespacedKey(this, "b_" + block.getX() + "_" + block.getY() + "_" + block.getZ());
    }

    private boolean isPlaced(Block block) {
        return block.getType() == Material.ANVIL
                && block.getChunk().getPersistentDataContainer().has(blockKey(block), PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        PersistentDataContainer data = block.getChunk().getPersistentDataContainer();
        if (isSuperAnvil(event.getItemInHand())) {
            data.set(blockKey(block), PersistentDataType.BYTE, (byte) 1);
        } else {
            data.remove(blockKey(block));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isPlaced(block)) return;
        block.getChunk().getPersistentDataContainer().remove(blockKey(block));
        event.setDropItems(false);
        if (event.getPlayer().getGameMode() != GameMode.CREATIVE) {
            block.getWorld().dropItemNaturally(block.getLocation(), createItem());
        }
    }

    /** Stops it falling like a normal anvil, and stops mobs from destroying it. */
    @EventHandler(ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent event) {
        if (isPlaced(event.getBlock())) {
            event.setCancelled(true);
            event.getBlock().getState().update(false, false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isPlaced);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isPlaced);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent event) {
        if (event.getBlocks().stream().anyMatch(this::isPlaced)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent event) {
        if (event.getBlocks().stream().anyMatch(this::isPlaced)) event.setCancelled(true);
    }

    private void open(Player player) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, 27, Component.text("Super Anvil: item + item = result"));
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = filler.getItemMeta();
        meta.displayName(Component.text(" "));
        filler.setItemMeta(meta);
        for (int slot = 0; slot < 27; slot++) {
            if (slot != FIRST && slot != SECOND && slot != RESULT) menu.inventory.setItem(slot, filler);
        }
        player.openInventory(menu.inventory);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        Player player = (Player) event.getWhoClicked();
        Inventory inv = menu.inventory;
        int raw = event.getRawSlot();

        // Double-click would pull items out of the preview slot.
        if (event.getClick() == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
            return;
        }

        if (raw == RESULT) {
            event.setCancelled(true);
            take(player, inv, event.getClick());
        } else if (raw >= 0 && raw < 27) {
            if (raw != FIRST && raw != SECOND) event.setCancelled(true);
        } else if (event.getClick().isShiftClick()) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            int target = isEmpty(inv.getItem(FIRST)) ? FIRST : isEmpty(inv.getItem(SECOND)) ? SECOND : -1;
            if (target == -1) return;
            inv.setItem(target, clicked.clone());
            event.setCurrentItem(null);
        }
        refreshSoon(inv);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        for (int raw : event.getRawSlots()) {
            if (raw < 27 && raw != FIRST && raw != SECOND) {
                event.setCancelled(true);
                return;
            }
        }
        refreshSoon(menu.inventory);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof Menu menu) {
            returnInputs((Player) event.getPlayer(), menu.inventory);
        }
    }

    private void returnInputs(Player player, Inventory inv) {
        for (int slot : new int[] {FIRST, SECOND}) {
            ItemStack item = inv.getItem(slot);
            if (isEmpty(item)) continue;
            inv.setItem(slot, null);
            for (ItemStack left : player.getInventory().addItem(item).values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), left);
            }
        }
        inv.setItem(RESULT, null);
    }

    private void refreshSoon(Inventory inv) {
        getServer().getScheduler().runTask(this,
                () -> inv.setItem(RESULT, combine(inv.getItem(FIRST), inv.getItem(SECOND))));
    }

    private void take(Player player, Inventory inv, ClickType click) {
        ItemStack result = combine(inv.getItem(FIRST), inv.getItem(SECOND));
        if (result == null) return;

        if (click.isShiftClick() && player.getInventory().firstEmpty() != -1) {
            player.getInventory().addItem(result);
        } else if ((click == ClickType.LEFT || click == ClickType.RIGHT) && isEmpty(player.getItemOnCursor())) {
            player.setItemOnCursor(result);
        } else {
            return;
        }

        ItemStack second = inv.getItem(SECOND);
        second.setAmount(second.getAmount() - 1);
        inv.setItem(SECOND, second.getAmount() > 0 ? second : null);
        inv.setItem(FIRST, null);
        inv.setItem(RESULT, null);
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    private static Map<Enchantment, Integer> enchantsOf(ItemMeta meta) {
        return meta instanceof EnchantmentStorageMeta book ? book.getStoredEnchants() : meta.getEnchants();
    }

    /** The first item is kept; the second gives it its enchantments (and repairs it if same type). */
    private ItemStack combine(ItemStack first, ItemStack second) {
        if (isEmpty(first) || isEmpty(second)) return null;

        ItemStack result = first.clone();
        ItemMeta meta = result.getItemMeta();
        ItemMeta other = second.getItemMeta();
        if (meta == null || other == null) return null;

        boolean changed = false;
        boolean overMax = getConfig().getBoolean("allow-over-max-level", false);

        for (Map.Entry<Enchantment, Integer> entry : enchantsOf(other).entrySet()) {
            Enchantment enchant = entry.getKey();
            int added = entry.getValue();
            int current = enchantsOf(meta).getOrDefault(enchant, 0);
            int level = Math.max(current, added);
            if (current == added && (overMax || current < enchant.getMaxLevel())) {
                level = Math.min(current + 1, 255);
            }
            if (level == current) continue;

            if (meta instanceof EnchantmentStorageMeta book) {
                book.addStoredEnchant(enchant, level, true);
            } else {
                meta.addEnchant(enchant, level, true);
            }
            changed = true;
        }

        int max = first.getType().getMaxDurability();
        if (max > 0 && first.getType() == second.getType()
                && meta instanceof Damageable damaged && other instanceof Damageable spare
                && damaged.hasDamage()) {
            int repaired = damaged.getDamage() - (max - spare.getDamage()) - max * 12 / 100;
            damaged.setDamage(Math.max(0, repaired));
            changed = true;
        }

        result.setItemMeta(meta);
        // Abilities go on after the meta so they are not overwritten.
        if (fuseAbilities(result, second)) changed = true;
        return changed ? result : null;
    }

    /** Copies what the second item can do onto the result. */
    private boolean fuseAbilities(ItemStack result, ItemStack source) {
        boolean changed = false;

        // Elytra flight
        if (source.hasData(DataComponentTypes.GLIDER) && !result.hasData(DataComponentTypes.GLIDER)) {
            result.setData(DataComponentTypes.GLIDER);
            changed = true;
        }
        changed |= copy(result, source, DataComponentTypes.DEATH_PROTECTION); // totem
        changed |= copy(result, source, DataComponentTypes.FOOD);
        changed |= copy(result, source, DataComponentTypes.CONSUMABLE);
        changed |= copy(result, source, DataComponentTypes.DAMAGE_RESISTANT); // fireproof
        changed |= fuseStats(result, source);
        return changed;
    }

    private <T> boolean copy(ItemStack result, ItemStack source, DataComponentType.Valued<T> type) {
        T value = source.getData(type);
        if (value == null || result.hasData(type)) return false;
        result.setData(type, value);
        return true;
    }

    /** Armor, damage, speed and so on. For the same stat from both, the better one wins. */
    private boolean fuseStats(ItemStack result, ItemStack source) {
        ItemAttributeModifiers extra = source.getData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (extra == null || extra.modifiers().isEmpty()) return false;

        Map<String, ItemAttributeModifiers.Entry> merged = new LinkedHashMap<>();
        ItemAttributeModifiers own = result.getData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (own != null) {
            for (ItemAttributeModifiers.Entry entry : own.modifiers()) merged.put(id(entry), entry);
        }

        boolean changed = false;
        for (ItemAttributeModifiers.Entry entry : extra.modifiers()) {
            ItemAttributeModifiers.Entry old = merged.get(id(entry));
            if (old == null || entry.modifier().getAmount() > old.modifier().getAmount()) {
                merged.put(id(entry), entry);
                changed = true;
            }
        }
        if (!changed) return false;

        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.itemAttributes();
        for (ItemAttributeModifiers.Entry entry : merged.values()) {
            builder.addModifier(entry.attribute(), entry.modifier());
        }
        result.setData(DataComponentTypes.ATTRIBUTE_MODIFIERS, builder.build());
        return true;
    }

    private static String id(ItemAttributeModifiers.Entry entry) {
        return entry.attribute().getKey() + "|" + entry.modifier().getKey();
    }
}
