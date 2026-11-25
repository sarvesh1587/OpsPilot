package com.opspilot.asset.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.asset.Asset;

/** PUT body: full replacement of editable fields + the version the client last saw. */
public record UpdateAssetRequest(
        @NotNull UUID customerId,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 60) String category,
        @Size(max = 100) String manufacturer,
        @Size(max = 100) String model,
        @Size(max = 100) String serialNumber,
        LocalDate installedOn,
        LocalDate warrantyExpiresOn,
        @Size(max = 300) String location,
        @Size(max = 2000) String notes,
        @NotNull @PositiveOrZero Long version) {

    public Asset.Details toDetails() {
        return new Asset.Details(customerId, name, category, manufacturer, model, serialNumber, installedOn,
                warrantyExpiresOn, location, notes);
    }
}
