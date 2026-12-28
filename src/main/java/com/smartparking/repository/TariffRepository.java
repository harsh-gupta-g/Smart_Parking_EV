package com.smartparking.repository;

import com.smartparking.model.TariffConfig;
import com.smartparking.model.enums.RateType;

import java.util.Optional;

public interface TariffRepository {

    Optional<TariffConfig> findByRateType(RateType rateType);

    Optional<String> getSetting(String settingKey);
}
