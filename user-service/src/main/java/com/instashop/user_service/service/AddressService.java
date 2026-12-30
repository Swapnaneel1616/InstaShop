package com.instashop.user_service.service;

import com.instashop.user_service.dto.AddressRequest;
import com.instashop.user_service.dto.AddressResponse;
import com.instashop.user_service.entity.Address;
import com.instashop.user_service.exception.ApiException;
import com.instashop.user_service.repository.AddressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AddressService {

    private static final int MAX_ADDRESSES = 10;

    private final AddressRepository addressRepository;
    private final UserProfileService profileService;

    @Transactional(readOnly = true)
    public List<AddressResponse> list(UUID userId) {
        return addressRepository.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public AddressResponse create(UUID userId, String email, AddressRequest request) {
        profileService.lockUser(userId, email);

        long count = addressRepository.countByUserId(userId);
        if (count >= MAX_ADDRESSES) {
            throw new ApiException("You can save at most " + MAX_ADDRESSES + " addresses",
                    HttpStatus.CONFLICT);
        }

        Address address = new Address();
        address.setUserId(userId);
        address.setDefaultAddress(count == 0);
        apply(address, request);
        return toResponse(addressRepository.saveAndFlush(address));
    }

    @Transactional
    public AddressResponse update(UUID userId, String email, UUID id, AddressRequest request) {
        profileService.lockUser(userId, email);

        Address address = findOwned(userId, id);
        apply(address, request);
        return toResponse(addressRepository.saveAndFlush(address));
    }

    @Transactional
    public void delete(UUID userId, String email, UUID id) {
        profileService.lockUser(userId, email);

        Address address = findOwned(userId, id);
        addressRepository.delete(address);
        addressRepository.flush();

        if (address.isDefaultAddress()) {
            List<Address> remaining = addressRepository.findByUserIdOrderByCreatedAtAsc(userId);
            if (!remaining.isEmpty()) {
                remaining.get(0).setDefaultAddress(true);
            }
        }
    }

    @Transactional
    public AddressResponse makeDefault(UUID userId, String email, UUID id) {
        profileService.lockUser(userId, email);

        Address address = findOwned(userId, id);
        for (Address other : addressRepository.findByUserIdOrderByCreatedAtAsc(userId)) {
            other.setDefaultAddress(other.getId().equals(id));
        }
        addressRepository.flush();
        return toResponse(address);
    }

    private Address findOwned(UUID userId, UUID id) {
        return addressRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException("Address not found", HttpStatus.NOT_FOUND));
    }

    private void apply(Address address, AddressRequest request) {
        address.setLabel(request.getLabel().trim());
        address.setLine1(request.getLine1().trim());
        address.setLine2(optional(request.getLine2()));
        address.setCity(request.getCity().trim());
        address.setState(optional(request.getState()));
        address.setPostalCode(request.getPostalCode().trim());
        address.setCountry(request.getCountry().trim());
    }

    private String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private AddressResponse toResponse(Address address) {
        return AddressResponse.builder()
                .id(address.getId())
                .label(address.getLabel())
                .line1(address.getLine1())
                .line2(address.getLine2())
                .city(address.getCity())
                .state(address.getState())
                .postalCode(address.getPostalCode())
                .country(address.getCountry())
                .defaultAddress(address.isDefaultAddress())
                .createdAt(address.getCreatedAt())
                .updatedAt(address.getUpdatedAt())
                .build();
    }
}