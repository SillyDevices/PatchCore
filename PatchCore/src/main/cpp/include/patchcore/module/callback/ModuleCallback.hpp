/*
 * PatchCore — Modular Synthesizer Engine
 * Copyright (c) 2025 Evgenii Petrov
 *
 * This file is part of PatchCore.
 *
 * PatchCore is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * PatchCore is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU AGPL License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Commercial licensing available: contact sillydevices@gmail.com
 */

#pragma once

#include "patchcore/module/callback/CallbackQueue.hpp"
#include <cstring>
#include <functional>
#include <string>
#include <utility>
#include <vector>

// Only primitive fields cross the bridge. No struct padding or native addresses.
template<class T>
struct CallbackFormat {
    std::string types;
    size_t size;
    std::function<void(const T&, uint8_t*)> encode;
};

namespace callback_detail {
template<class Field>
constexpr char type() {
    static_assert(std::is_same_v<Field, int32_t> || std::is_same_v<Field, int64_t> ||
                  std::is_same_v<Field, float> || std::is_same_v<Field, double>,
                  "Callback fields must be int32_t, int64_t, float or double");
    if constexpr (std::is_same_v<Field, int32_t>) return 'I';
    if constexpr (std::is_same_v<Field, int64_t>) return 'J';
    if constexpr (std::is_same_v<Field, float>) return 'F';
    return 'D';
}

template<class Field>
void write(uint8_t*& out, Field field) {
    std::conditional_t<sizeof(Field) == 4, uint32_t, uint64_t> bits;
    std::memcpy(&bits, &field, sizeof(field));
    for (size_t i = 0; i < sizeof(field); ++i) {
        *out++ = static_cast<uint8_t>(bits >> (8 * i));
    }
}
} // namespace callback_detail

template<class T, class... Fields>
CallbackFormat<T> callbackFormat(Fields T::*... fields) {
    static_assert(sizeof...(fields) > 0);
    return {{callback_detail::type<Fields>()...}, (sizeof(Fields) + ...),
            [fields...](const T& event, uint8_t* out) {
                (callback_detail::write(out, event.*fields), ...);
            }};
}

class BaseModuleCallback {
public:
    explicit BaseModuleCallback(std::string name) : name(std::move(name)) {}
    virtual ~BaseModuleCallback() = default;
    const std::string& getName() const { return name; }
    virtual const std::string& fieldTypes() const = 0;
    virtual void setEnabled(bool enabled) = 0;
    // Consumer-owned buffer, valid up to the next read. A null result means retry.
    virtual const uint8_t* tryRead(size_t size) = 0;
    virtual uint64_t droppedEventCount() const = 0;

private:
    const std::string name;
};

template<class T>
class ModuleCallback final : public BaseModuleCallback {
public:
    ModuleCallback(std::string name, CallbackFormat<T> format,
                   size_t capacity = CallbackQueue<T>::DefaultCapacity)
        : BaseModuleCallback(std::move(name)), format(std::move(format)),
          queue(capacity), buffer(this->format.size) {}

    bool emit(const T& event) noexcept { return queue.enqueue(event); }
    const std::string& fieldTypes() const override { return format.types; }
    void setEnabled(bool enabled) override {
        if (enabled) queue.enable();
        else queue.disable();
    }
    uint64_t droppedEventCount() const override { return queue.droppedEventCount(); }
    const uint8_t* tryRead(size_t size) override {
        T event{};
        if (size != buffer.size() || !queue.tryDequeue(event)) return nullptr;
        format.encode(event, buffer.data());
        return buffer.data();
    }

private:
    const CallbackFormat<T> format;
    CallbackQueue<T> queue;
    std::vector<uint8_t> buffer;
};
