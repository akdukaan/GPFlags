package me.ryanhamshire.GPFlags;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UpdateChecker {

    private static final Pattern VERSION = Pattern.compile("v?(\\d+(?:\\.\\d+)*)(.*)");

    public static void run(JavaPlugin plugin, String projectName) {
        new Thread(() -> {
            try {
                checkForUpdates(plugin, projectName);
            } catch (Throwable ignored) {}
        }).start();
    }

    public static void checkForUpdates(JavaPlugin plugin, String projectName) {
        // Get current version
        String usingVersion = plugin.getDescription().getVersion();

        // Get the highest release from Modrinth, which lists versions by date
        final JsonElement json = getJsonAs(projectName, usingVersion);
        if (json == null) return;
        String latestVersion = usingVersion;
        for (JsonElement element : json.getAsJsonArray()) {
            JsonObject version = element.getAsJsonObject();
            if (!version.get("version_type").getAsString().equals("release")) continue;
            String versionNumber = version.get("version_number").getAsString();
            if (compareVersions(versionNumber, latestVersion) > 0) latestVersion = versionNumber;
        }

        // Compare versions
        if (compareVersions(usingVersion, latestVersion) < 0) {
            plugin.getLogger().warning("You are using " + plugin.getName() + " version " + usingVersion + " which is outdated. Please update to version " + latestVersion + " at https://modrinth.com/plugin/" + projectName + ".");
        }
    }

    private static JsonElement getJsonAs(String projectName, String usingVersion) {
        String userAgent = projectName + "/" + usingVersion;
        HttpURLConnection connection = null;
        final JsonElement json;
        try {
            connection = (HttpURLConnection) new URL("https://api.modrinth.com/v2/project/" + projectName + "/version").openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", userAgent);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            // JsonParser.parseReader does not exist on 1.17 and older
            json = new JsonParser().parse(new InputStreamReader(connection.getInputStream()));
        } catch (final IOException e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return json;
    }

    /**
     * Compares two version strings to determine which is newer
     * @param versionA
     * @param versionB
     * @return a positive number if version A is newer
     *         0                 if versions are the same or could not be determined
     *         a negative number if version B is newer
     */
    public static int compareVersions(String versionA, String versionB) {
        // Build metadata, such as +123, doesn't affect which is newer
        Matcher a = VERSION.matcher(versionA.replaceAll("\\+.*", ""));
        Matcher b = VERSION.matcher(versionB.replaceAll("\\+.*", ""));
        if (!a.matches() || !b.matches()) return 0;

        // Compare the numbers, treating missing ones as 0
        String[] aNumbers = a.group(1).split("\\.");
        String[] bNumbers = b.group(1).split("\\.");
        for (int i = 0; i < Math.max(aNumbers.length, bNumbers.length); i++) {
            BigInteger aNumber = new BigInteger(i < aNumbers.length ? aNumbers[i] : "0");
            BigInteger bNumber = new BigInteger(i < bNumbers.length ? bNumbers[i] : "0");
            int result = aNumber.compareTo(bNumber);
            if (result != 0) return result;
        }

        // The numbers are the same, so 1.0 is newer than 1.0-SNAPSHOT or 1.0-beta1.
        // If both have a suffix, we can't tell.
        return Boolean.compare(a.group(2).isEmpty(), b.group(2).isEmpty());
    }
}
