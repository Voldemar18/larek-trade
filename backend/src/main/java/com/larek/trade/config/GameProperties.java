package com.larek.trade.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "game")
public class GameProperties {

    private final Clock clock = new Clock();
    private final Simulation simulation = new Simulation();
    private final Security security = new Security();
    private final City city = new City();

    public Clock getClock() {
        return clock;
    }

    public Simulation getSimulation() {
        return simulation;
    }

    public Security getSecurity() {
        return security;
    }

    public City getCity() {
        return city;
    }

    public static class Clock {
        private boolean enabled = true;
        private int tickSeconds = 45;
        private int dayStartHour = 8;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getTickSeconds() {
            return tickSeconds;
        }

        public void setTickSeconds(int tickSeconds) {
            this.tickSeconds = tickSeconds;
        }

        public int getDayStartHour() {
            return dayStartHour;
        }

        public void setDayStartHour(int dayStartHour) {
            this.dayStartHour = dayStartHour;
        }
    }

    public static class Simulation {
        private int maxSalesPerTick = 400;
        private int maxProductsPerStorePerTick = 60;
        private int historyRetentionDays = 120;

        public int getMaxSalesPerTick() {
            return maxSalesPerTick;
        }

        public void setMaxSalesPerTick(int maxSalesPerTick) {
            this.maxSalesPerTick = maxSalesPerTick;
        }

        public int getMaxProductsPerStorePerTick() {
            return maxProductsPerStorePerTick;
        }

        public void setMaxProductsPerStorePerTick(int maxProductsPerStorePerTick) {
            this.maxProductsPerStorePerTick = maxProductsPerStorePerTick;
        }

        public int getHistoryRetentionDays() {
            return historyRetentionDays;
        }

        public void setHistoryRetentionDays(int historyRetentionDays) {
            this.historyRetentionDays = historyRetentionDays;
        }
    }

    public static class Security {
        private String apiKey = "";

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }
    }

    public static class City {
        private long seed = 20250101L;
        private int size = 260;

        public long getSeed() {
            return seed;
        }

        public void setSeed(long seed) {
            this.seed = seed;
        }

        public int getSize() {
            return size;
        }

        public void setSize(int size) {
            this.size = size;
        }
    }
}