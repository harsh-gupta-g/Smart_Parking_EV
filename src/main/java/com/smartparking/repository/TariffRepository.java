package com.smartparking.repository;

import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.RateType;

import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface TariffRepository {

    Optional<TariffConfig> findByRateType(RateType rateType);

    List<TariffConfig> findAllOrdered();

    void updateTariff(Connection connection, TariffConfig updatedTariff);

    Optional<String> getSetting(String settingKey);

    Map<String, String> findAllSettings();

    void upsertSetting(Connection connection, String settingKey, String settingValue);
}
