package dev.valhalla.bane;

import dev.valhalla.bane.core.Boss;
import dev.valhalla.bane.util.Text;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class BaneCommand implements TabExecutor {
    private final ValhallaPlugin plugin;

    BaneCommand(ValhallaPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "spawn" -> {
                if (!(sender instanceof Player p)) return say(sender, "<red>Use no jogo.");
                int tier = args.length > 1 ? parse(args[1]) : 1;
                if (tier < 1 || tier > 3) return say(sender, "<red>Tier deve ser 1, 2 ou 3.");
                String id = args.length > 2 ? args[2] : null;
                Location at = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(8));
                at.setY(p.getLocation().getY() + 1);
                if (plugin.bossManager().spawn(at, tier, id) == null)
                    return say(sender, "<red>Não foi possível invocar (id inválido ou mundo em modo pacífico).");
                return say(sender, "<green>Invocado.");
            }
            case "list" -> {
                if (plugin.bossManager().all().isEmpty()) return say(sender, "<gray>Nenhum chefe desperto.");
                for (Boss b : plugin.bossManager().all()) {
                    Location l = b.entity().getLocation();
                    say(sender, "<gray>T" + b.tier() + " <white>" + b.name() + " <dark_gray>@ " + l.getWorld().getName()
                            + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
                }
                return true;
            }
            case "remove" -> {
                int n = plugin.bossManager().removeAll();
                return say(sender, "<yellow>" + n + " chefe(s) removido(s).");
            }
            case "item" -> {
                if (args.length < 2) return say(sender, "<red>/bane item <id> [jogador]");
                Player target = args.length > 2 ? plugin.getServer().getPlayerExact(args[2])
                        : sender instanceof Player p ? p : null;
                if (target == null) return say(sender, "<red>Jogador não encontrado.");
                var item = plugin.loot().build(args[1]);
                if (item == null) return say(sender, "<red>Item inexistente em loots.yml.");
                plugin.loot().give(target, item);
                return say(sender, "<green>Entregue.");
            }
            case "reload" -> {
                plugin.reloadAll();
                return say(sender, "<green>Configurações recarregadas. Chefes já vivos mantêm vida e nome.");
            }
            default -> {
                return say(sender, "<gold>/bane spawn <1|2|3> [boss] <gray>| <gold>list <gray>| <gold>remove <gray>| <gold>item <id> [jogador] <gray>| <gold>reload");
            }
        }
    }

    private boolean say(CommandSender s, String msg) {
        s.sendMessage(Text.mm(msg));
        return true;
    }

    private int parse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    private Set<String> keys(org.bukkit.configuration.ConfigurationSection s) {
        return s == null ? Set.of() : s.getKeys(false);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) out.addAll(List.of("spawn", "list", "remove", "item", "reload"));
        else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) out.addAll(List.of("1", "2", "3"));
        else if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) out.addAll(keys(plugin.bosses().getConfigurationSection("bosses")));
        else if (args.length == 2 && args[0].equalsIgnoreCase("item")) out.addAll(keys(plugin.loots().getConfigurationSection("itens")));
        else return null;
        String last = args[args.length - 1].toLowerCase();
        out.removeIf(s -> !s.toLowerCase().startsWith(last));
        return out;
    }
}
