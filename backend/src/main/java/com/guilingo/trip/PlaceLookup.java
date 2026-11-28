package com.guilingo.trip;

import com.guilingo.catalog.PlaceView;

import java.util.Optional;

public interface PlaceLookup {
    Optional<PlaceView> findPlace(String id);
}
