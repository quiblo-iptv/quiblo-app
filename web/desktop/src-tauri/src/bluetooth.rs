/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! The radio under Quiblo Remote on Windows: this computer as something a phone can find and write to.
//!
//! What is said over it is `quiblo_bridge::remote`. Nothing is paired in Windows' own settings, and no key press goes
//! through Windows: the phone talks to Quiblo and to nothing else on this computer.

use quiblo_bridge::remote::{KnownPhone, Receiver, SERVICE, TO_PHONE, TO_QUIBLO};
use std::sync::{Arc, Mutex, MutexGuard, PoisonError};
use windows::Devices::Bluetooth::GenericAttributeProfile::{
    GattCharacteristicProperties, GattLocalCharacteristic, GattLocalCharacteristicParameters, GattLocalService,
    GattProtectionLevel, GattServiceProvider, GattServiceProviderAdvertisingParameters, GattWriteOption,
    GattWriteRequestedEventArgs,
};
use windows::Devices::Bluetooth::{BluetoothAdapter, BluetoothError};
use windows::Devices::Radios::RadioState;
use windows::Foundation::TypedEventHandler;
use windows::Storage::Streams::{DataReader, DataWriter};
use windows::core::{GUID, Ref, Result};

/// Why a phone cannot find this computer.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Silence {
    /// It would, with Bluetooth on.
    Off,
    /// There is no Bluetooth, or none that can be found by others.
    None,
}

/// Found from [`Radio::start`] until it is dropped.
pub struct Radio {
    receiver: Arc<Mutex<Receiver>>,
    provider: GattServiceProvider,
    to_phone: GattLocalCharacteristic,
}

impl Radio {
    /// Waits for Windows, so not on a thread that anybody else needs.
    pub fn start(receiver: Receiver) -> std::result::Result<Self, Silence> {
        // Windows has an error for "there is none", and gives no adapter at all on a computer without one.
        let adapter = BluetoothAdapter::GetDefaultAsync().and_then(|it| it.join()).map_err(|_| Silence::None)?;
        if !adapter.IsPeripheralRoleSupported().unwrap_or(false) {
            return Err(Silence::None);
        }
        let radio = adapter.GetRadioAsync().and_then(|it| it.join()).map_err(|_| Silence::None)?;
        if radio.State() != Ok(RadioState::On) {
            return Err(Silence::Off);
        }
        Self::offer(Arc::new(Mutex::new(receiver))).map_err(|_| Silence::None)
    }

    fn offer(receiver: Arc<Mutex<Receiver>>) -> Result<Self> {
        let created = GattServiceProvider::CreateAsync(GUID::from_u128(SERVICE))?.join()?;
        if created.Error()? != BluetoothError::Success {
            return Err(windows::core::Error::empty());
        }
        let provider = created.ServiceProvider()?;
        let service = provider.Service()?;
        let to_phone = characteristic(&service, TO_PHONE, GattCharacteristicProperties::Notify)?;
        let to_quiblo = characteristic(&service, TO_QUIBLO, GattCharacteristicProperties::Write)?;

        let listener = Arc::clone(&receiver);
        to_phone.SubscribedClientsChanged(&TypedEventHandler::new(
            move |phones: Ref<GattLocalCharacteristic>, _| {
                lock(&listener).keep_only(&links(phones.ok()?)?);
                Ok(())
            },
        ))?;
        let (listener, answers) = (Arc::clone(&receiver), to_phone.clone());
        to_quiblo.WriteRequested(&TypedEventHandler::new(move |_, written: Ref<GattWriteRequestedEventArgs>| {
            let written = written.ok()?;
            let deferral = written.GetDeferral()?;
            let result = hear(&listener, &answers, written);
            deferral.Complete()?;
            result
        }))?;

        let parameters = GattServiceProviderAdvertisingParameters::new()?;
        parameters.SetIsConnectable(true)?;
        parameters.SetIsDiscoverable(true)?;
        provider.StartAdvertisingWithParameters(&parameters)?;
        Ok(Self { receiver, provider, to_phone })
    }

    pub fn wait_for_new(&self, is_waiting: bool) {
        lock(&self.receiver).wait_for_new(is_waiting);
    }

    /// Somebody answered the question on the screen. Gives the phone, if it is to be remembered.
    pub fn answer(&self, is_yes: bool) -> Option<KnownPhone> {
        if is_yes {
            let (link, message, phone) = lock(&self.receiver).accept()?;
            let _ = tell(&self.to_phone, &link, &message);
            Some(phone)
        } else {
            let (link, message) = lock(&self.receiver).refuse()?;
            let _ = tell(&self.to_phone, &link, &message);
            None
        }
    }

    pub fn forget(&self, key: &[u8; 32]) {
        let goodbyes = lock(&self.receiver).forget(key);
        for (link, message) in goodbyes {
            let _ = tell(&self.to_phone, &link, &message);
        }
    }
}

impl Drop for Radio {
    fn drop(&mut self) {
        let _ = self.provider.StopAdvertising();
        // A phone that is still there lets go of what it held.
        lock(&self.receiver).keep_only(&[]);
    }
}

fn characteristic(
    service: &GattLocalService,
    id: u128,
    use_of: GattCharacteristicProperties,
) -> Result<GattLocalCharacteristic> {
    let parameters = GattLocalCharacteristicParameters::new()?;
    parameters.SetCharacteristicProperties(use_of)?;
    // Windows' own pairing would ask in Windows' settings. The conversation has its own question and its own seal.
    parameters.SetWriteProtectionLevel(GattProtectionLevel::Plain)?;
    parameters.SetReadProtectionLevel(GattProtectionLevel::Plain)?;
    service.CreateCharacteristicAsync(GUID::from_u128(id), &parameters)?.join()?.Characteristic()
}

/// One message. The phone waits for the answer to its write before it writes again, which keeps them in order.
fn hear(
    receiver: &Mutex<Receiver>,
    to_phone: &GattLocalCharacteristic,
    written: &GattWriteRequestedEventArgs,
) -> Result<()> {
    let link = written.Session()?.DeviceId()?.Id()?.to_string();
    let request = written.GetRequestAsync()?.join()?;
    let reader = DataReader::FromBuffer(&request.Value()?)?;
    let mut message = vec![0; reader.UnconsumedBufferLength()? as usize];
    reader.ReadBytes(&mut message)?;
    let reply = lock(receiver).receive(&link, &message);
    if request.Option()? == GattWriteOption::WriteWithResponse {
        request.Respond()?;
    }
    match reply.answer {
        Some(answer) => tell(to_phone, &link, &answer),
        None => Ok(()),
    }
}

fn tell(to_phone: &GattLocalCharacteristic, link: &str, message: &[u8]) -> Result<()> {
    let writer = DataWriter::new()?;
    writer.WriteBytes(message)?;
    let message = writer.DetachBuffer()?;
    for phone in to_phone.SubscribedClients()? {
        if phone.Session()?.DeviceId()?.Id()? == link {
            to_phone.NotifyValueForSubscribedClientAsync(&message, &phone)?.join()?;
        }
    }
    Ok(())
}

fn links(to_phone: &GattLocalCharacteristic) -> Result<Vec<String>> {
    to_phone.SubscribedClients()?.into_iter().map(|it| Ok(it.Session()?.DeviceId()?.Id()?.to_string())).collect()
}

fn lock(receiver: &Mutex<Receiver>) -> MutexGuard<'_, Receiver> {
    receiver.lock().unwrap_or_else(PoisonError::into_inner)
}
