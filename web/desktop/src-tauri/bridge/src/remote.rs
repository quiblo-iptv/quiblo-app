/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! Quiblo Remote over Bluetooth, as far as a radio does not matter: Quiblo's end of the conversation, for each phone
//! that is near. `RemoteProtocol.kt` in `:core:remote` has the rules and the reasons, and the phone's end.

use chacha20poly1305::aead::{Aead, KeyInit};
use chacha20poly1305::{ChaCha20Poly1305, Key, Nonce};
use ring::agreement::{self, ECDH_P256, EphemeralPrivateKey, UnparsedPublicKey};
use ring::{digest, hmac};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

use crate::phone::KeyState;

pub const SERVICE: u128 = 0x4b22a69e_4cba_4656_91e0_b00fc16bb61c;
/// The phone writes here.
pub const TO_QUIBLO: u128 = 0xdee0a4a9_13ae_4127_8529_2313daf4b6d2;
/// And hears from here.
pub const TO_PHONE: u128 = 0x59682d52_d00b_49da_b86b_1f02ec84e075;

const VERSION: u8 = 1;
const MAX_MESSAGE_BYTES: usize = 157;
const MAX_NAME_BYTES: usize = 48;
const ID_BYTES: usize = 8;
const NONCE_BYTES: usize = 16;
const PUBLIC_KEY_BYTES: usize = 65;
const KEY_BYTES: usize = 32;
const CIPHER_NONCE_BYTES: usize = 12;

/// `Message.Kind`: the first byte of a message.
mod kind {
    pub const HELLO: u8 = 1;
    pub const PAIR: u8 = 2;
    pub const REVEAL: u8 = 3;
    pub const OPEN: u8 = 4;
    pub const SEALED: u8 = 5;
    pub const QUIBLO: u8 = 17;
    pub const ANSWER: u8 = 18;
    pub const YES: u8 = 19;
    pub const NO: u8 = 20;
    pub const OPENED: u8 = 21;
    pub const UNKNOWN: u8 = 22;
    pub const CLOSED: u8 = 23;
    pub const BYE: u8 = 24;
}

/// `RemoteButton`, each at its place, by the names `RemoteKey` has in `web/src/platform/platform.ts`. The ones without
/// a name do nothing on a computer, whose own keyboard has them, and the phone is told so.
const BUTTONS: [Option<&str>; 15] = [
    Some("up"),
    Some("down"),
    Some("left"),
    Some("right"),
    Some("ok"),
    Some("back"),
    Some("playPause"),
    Some("rewind"),
    Some("forward"),
    Some("channelUp"),
    Some("channelDown"),
    Some("erase"),
    None,
    None,
    None,
];
const STATES: [KeyState; 3] = [KeyState::Down, KeyState::Repeat, KeyState::Up];

/// A phone that may be the remote. The page keeps these, encrypted as it keeps a password.
#[derive(Clone, Deserialize, Serialize)]
pub struct KnownPhone {
    pub name: String,
    pub key: [u8; KEY_BYTES],
}

impl KnownPhone {
    fn id(&self) -> [u8; ID_BYTES] {
        *derive(&self.key, &[0; KEY_BYTES], "id").first_chunk().expect("a hash is longer")
    }
}

/// Never the key.
impl std::fmt::Debug for KnownPhone {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("KnownPhone").finish_non_exhaustive()
    }
}

#[derive(Clone, Debug, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase", tag = "type")]
pub enum RemoteEvent {
    /// What there is to show now: a new phone with the number that has to be on it too, and the phones that are the
    /// remote.
    State {
        question: Option<Question>,
        connected: Vec<String>,
    },
    Key {
        key: &'static str,
        state: KeyState,
    },
    Text {
        text: String,
    },
}

#[derive(Clone, Debug, Eq, PartialEq, Serialize)]
pub struct Question {
    pub phone: String,
    pub number: String,
}

/// What to do about a message.
#[derive(Debug, Default, Eq, PartialEq)]
pub struct Reply {
    pub answer: Option<Vec<u8>>,
    /// Hang up, once the answer is out.
    pub is_over: bool,
}

/// `QuibloReceiver.kt`: every phone that is near, under the name the radio has for its link.
pub struct Receiver {
    id: [u8; ID_BYTES],
    name: String,
    phones: Vec<KnownPhone>,
    /// While somebody looks at the screen that asks for a new phone.
    is_waiting_for_new: bool,
    links: BTreeMap<String, Link>,
    /// The link the question is about. There is one at a time: a second phone would change the number under a thumb.
    asking: Option<(String, Question)>,
    on_event: Box<dyn Fn(RemoteEvent) + Send>,
}

#[derive(Default)]
struct Link {
    pairing: Option<Pairing>,
    /// Waits for the yes.
    asked: Option<KnownPhone>,
    session: Option<Session>,
    held: Vec<&'static str>,
}

struct Pairing {
    promise: [u8; 32],
    phone: String,
    key: EphemeralPrivateKey,
    public: Vec<u8>,
    nonce: [u8; NONCE_BYTES],
}

struct Session {
    phone: KnownPhone,
    seal: Seal,
    /// It has shown that it has the key.
    is_connected: bool,
}

impl Receiver {
    pub fn new(
        id: [u8; ID_BYTES],
        name: &str,
        phones: Vec<KnownPhone>,
        on_event: impl Fn(RemoteEvent) + Send + 'static,
    ) -> Self {
        Self {
            id,
            name: fitting(name, MAX_NAME_BYTES).to_owned(),
            phones,
            is_waiting_for_new: false,
            links: BTreeMap::new(),
            asking: None,
            on_event: Box::new(on_event),
        }
    }

    pub fn wait_for_new(&mut self, is_waiting: bool) {
        self.is_waiting_for_new = is_waiting;
    }

    /// Whether there is anybody to listen for.
    pub fn is_wanted(&self) -> bool {
        self.is_waiting_for_new || !self.phones.is_empty()
    }

    pub fn receive(&mut self, link: &str, message: &[u8]) -> Reply {
        // What makes no sense, or does not open, ends the conversation.
        let reply = self.hear(link, message).unwrap_or(Reply { answer: Some(vec![kind::BYE]), is_over: true });
        if reply.is_over {
            self.gone(link);
        }
        reply
    }

    fn hear(&mut self, link: &str, message: &[u8]) -> Option<Reply> {
        if message.len() > MAX_MESSAGE_BYTES {
            return None;
        }
        let (&kind, body) = message.split_first()?;
        let answer = match kind {
            kind::HELLO => Some(self.introduce()),
            kind::PAIR if !self.may_pair(link) => {
                return Some(Reply { answer: Some(vec![kind::CLOSED]), is_over: true });
            }
            kind::PAIR => Some(self.pair(link, body)?),
            kind::REVEAL => {
                self.reveal(link, body)?;
                None
            }
            kind::OPEN => Some(self.open(link, body)?),
            kind::SEALED => {
                self.press(link, body)?;
                None
            }
            _ => return None,
        };
        Some(Reply { answer, is_over: false })
    }

    fn may_pair(&self, link: &str) -> bool {
        self.is_waiting_for_new && self.asking.as_ref().is_none_or(|(asking, _)| asking == link)
    }

    fn introduce(&self) -> Vec<u8> {
        let buttons = BUTTONS
            .iter()
            .enumerate()
            .filter(|(_, name)| name.is_some())
            .fold(0u16, |all, (place, _)| all | 1 << place);
        [&[kind::QUIBLO, VERSION], &self.id[..], &buttons.to_be_bytes(), self.name.as_bytes()].concat()
    }

    fn pair(&mut self, link: &str, body: &[u8]) -> Option<Vec<u8>> {
        let (promise, name) = body.split_first_chunk()?;
        let key = EphemeralPrivateKey::generate(&ECDH_P256, &ring::rand::SystemRandom::new()).ok()?;
        let public = key.compute_public_key().ok()?.as_ref().to_vec();
        let nonce = nonce();
        let answer = [&[kind::ANSWER], &public[..], &nonce].concat();
        let phone = String::from_utf8_lossy(name).trim().to_owned();
        let from = self.links.entry(link.to_owned()).or_default();
        from.asked = None;
        from.pairing = Some(Pairing { promise: *promise, phone, key, public, nonce });
        Some(answer)
    }

    fn reveal(&mut self, link: &str, body: &[u8]) -> Option<()> {
        let from = self.links.get_mut(link)?;
        let mine = from.pairing.take()?;
        let (phone_key, rest) = body.split_first_chunk::<PUBLIC_KEY_BYTES>()?;
        let phone_nonce = rest.first_chunk::<NONCE_BYTES>()?;
        if sha256(&[phone_key, phone_nonce]) != mine.promise {
            return None;
        }
        let theirs = UnparsedPublicKey::new(&ECDH_P256, phone_key);
        let key = agreement::agree_ephemeral(mine.key, &theirs, |secret| pair_key(secret, phone_nonce, &mine.nonce));
        from.asked = Some(KnownPhone { name: mine.phone.clone(), key: key.ok()? });
        let number = number_of(phone_key, &mine.public, phone_nonce, &mine.nonce);
        self.asking = Some((link.to_owned(), Question { phone: mine.phone, number }));
        self.tell_state();
        Some(())
    }

    fn open(&mut self, link: &str, body: &[u8]) -> Option<Vec<u8>> {
        let (id, rest) = body.split_first_chunk::<ID_BYTES>()?;
        let phone_nonce = rest.first_chunk::<NONCE_BYTES>()?;
        let Some(phone) = self.phones.iter().find(|it| it.id() == *id).cloned() else {
            return Some(vec![kind::UNKNOWN]);
        };
        let nonce = nonce();
        let salt = [&phone_nonce[..], &nonce].concat();
        let name = Seal::new(derive(&phone.key, &salt, "to phone")).close(self.name.as_bytes());
        let seal = Seal::new(derive(&phone.key, &salt, "to Quiblo"));
        let from = self.links.entry(link.to_owned()).or_default();
        from.session = Some(Session { phone, seal, is_connected: false });
        Some([&[kind::OPENED], &nonce[..], &name].concat())
    }

    fn press(&mut self, link: &str, sealed: &[u8]) -> Option<()> {
        let from = self.links.get_mut(link)?;
        let session = from.session.as_mut()?;
        let press = session.seal.open(sealed)?;
        if !session.is_connected {
            session.is_connected = true;
            self.tell_state();
            return Some(());
        }
        // What a newer phone may say and this does not know is left out, and is no reason to hang up.
        match press.split_first() {
            Some((1, &[button, state])) => {
                let button = BUTTONS.get(usize::from(button)).copied().flatten();
                if let (Some(key), Some(&state)) = (button, STATES.get(usize::from(state)))
                    && from.is_news(key, state)
                {
                    (self.on_event)(RemoteEvent::Key { key, state });
                }
            }
            Some((2, text)) => (self.on_event)(RemoteEvent::Text { text: String::from_utf8_lossy(text).into_owned() }),
            _ => {}
        }
        Some(())
    }

    /// Yes. Gives the link, what to send there, and the phone for the page to remember.
    pub fn accept(&mut self) -> Option<(String, Vec<u8>, KnownPhone)> {
        let (link, _) = self.asking.take()?;
        let phone = self.links.get_mut(&link)?.asked.take()?;
        self.phones.push(phone.clone());
        self.tell_state();
        Some((link, vec![kind::YES], phone))
    }

    pub fn refuse(&mut self) -> Option<(String, Vec<u8>)> {
        let (link, _) = self.asking.take()?;
        if let Some(from) = self.links.get_mut(&link) {
            from.asked = None;
        }
        self.tell_state();
        Some((link, vec![kind::NO]))
    }

    /// The phone may no longer be the remote. Gives whatever link it has, and what to say there.
    pub fn forget(&mut self, key: &[u8; KEY_BYTES]) -> Vec<(String, Vec<u8>)> {
        self.phones.retain(|it| it.key != *key);
        let is_its = |link: &Link| link.session.as_ref().is_some_and(|it| it.phone.key == *key);
        let its: Vec<String> = self.links.iter().filter(|(_, it)| is_its(it)).map(|(name, _)| name.clone()).collect();
        its.iter().for_each(|link| self.gone(link));
        its.into_iter().map(|link| (link, vec![kind::BYE])).collect()
    }

    /// The radio has only these links left.
    pub fn keep_only(&mut self, links: &[String]) {
        let gone: Vec<String> = self.links.keys().filter(|it| !links.contains(it)).cloned().collect();
        gone.iter().for_each(|link| self.gone(link));
    }

    /// The phone went away, and lets go of whatever it was holding down.
    pub fn gone(&mut self, link: &str) {
        let Some(former) = self.links.remove(link) else { return };
        for key in former.held {
            (self.on_event)(RemoteEvent::Key { key, state: KeyState::Up });
        }
        let was_asking = self.asking.take_if(|(asking, _)| asking == link).is_some();
        if was_asking || former.session.is_some_and(|it| it.is_connected) {
            self.tell_state();
        }
    }

    fn tell_state(&self) {
        let mut connected: Vec<String> = Vec::new();
        for session in self.links.values().filter_map(|it| it.session.as_ref()).filter(|it| it.is_connected) {
            if !connected.contains(&session.phone.name) {
                connected.push(session.phone.name.clone());
            }
        }
        let question = self.asking.as_ref().map(|(_, question)| question.clone());
        (self.on_event)(RemoteEvent::State { question, connected });
    }
}

impl Link {
    /// Whether [state] follows from what was pressed before, and remembers it.
    fn is_news(&mut self, key: &'static str, state: KeyState) -> bool {
        let is_held = self.held.contains(&key);
        match state {
            KeyState::Down if !is_held => self.held.push(key),
            KeyState::Up => self.held.retain(|it| *it != key),
            _ => {}
        }
        is_held != (state == KeyState::Down)
    }
}

/// `Seal` in `RemoteKeys.kt`: one direction of one connection. Each message has the number of its place, so one that
/// is lost, said twice, changed, or out of its place does not open.
struct Seal {
    cipher: ChaCha20Poly1305,
    count: u64,
}

impl Seal {
    fn new(key: [u8; KEY_BYTES]) -> Self {
        Self { cipher: ChaCha20Poly1305::new(&Key::from(key)), count: 0 }
    }

    fn nonce(&mut self) -> Nonce {
        let mut nonce = [0; CIPHER_NONCE_BYTES];
        nonce[4..].copy_from_slice(&self.count.to_be_bytes());
        self.count += 1;
        Nonce::from(nonce)
    }

    fn close(&mut self, message: &[u8]) -> Vec<u8> {
        let nonce = self.nonce();
        self.cipher.encrypt(&nonce, message).expect("a short message")
    }

    fn open(&mut self, sealed: &[u8]) -> Option<Vec<u8>> {
        let nonce = self.nonce();
        self.cipher.decrypt(&nonce, sealed).ok()
    }
}

/// HKDF with SHA-256, of which one block is all that is ever needed.
fn derive(secret: &[u8], salt: &[u8], purpose: &str) -> [u8; KEY_BYTES] {
    let extracted = hmac::sign(&hmac::Key::new(hmac::HMAC_SHA256, salt), secret);
    let expanded = hmac::sign(
        &hmac::Key::new(hmac::HMAC_SHA256, extracted.as_ref()),
        &[b"Quiblo Remote 1 ", purpose.as_bytes(), &[1]].concat(),
    );
    *expanded.as_ref().first_chunk().expect("the size of the hash")
}

fn pair_key(secret: &[u8], phone_nonce: &[u8], quiblo_nonce: &[u8]) -> [u8; KEY_BYTES] {
    derive(secret, &[phone_nonce, quiblo_nonce].concat(), "pair")
}

/// The six digits on both screens.
fn number_of(phone_key: &[u8], quiblo_key: &[u8], phone_nonce: &[u8], quiblo_nonce: &[u8]) -> String {
    let hash = sha256(&[b"Quiblo Remote 1 number", phone_key, quiblo_key, phone_nonce, quiblo_nonce]);
    let number = u32::from_be_bytes(*hash.first_chunk().expect("a hash is longer")) % 1_000_000;
    format!("{number:06}")
}

fn sha256(parts: &[&[u8]]) -> [u8; 32] {
    *digest::digest(&digest::SHA256, &parts.concat()).as_ref().first_chunk().expect("the size of the hash")
}

fn nonce() -> [u8; NONCE_BYTES] {
    let mut bytes = [0; NONCE_BYTES];
    getrandom::fill(&mut bytes).expect("the system has random numbers");
    bytes
}

/// As much of [text] as fits, without half a letter at the end.
fn fitting(text: &str, bytes: usize) -> &str {
    &text[..text.floor_char_boundary(bytes)]
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::{Arc, Mutex};

    /// The phone's end, as short as it can be: `PhoneSide.kt` is the real one.
    struct Phone {
        key: Option<[u8; KEY_BYTES]>,
        to_quiblo: Option<Seal>,
    }

    impl Phone {
        fn pair(&mut self, quiblo: &mut Receiver, link: &str, name: &str) -> String {
            let secret = EphemeralPrivateKey::generate(&ECDH_P256, &ring::rand::SystemRandom::new()).unwrap();
            let public = secret.compute_public_key().unwrap().as_ref().to_vec();
            let own = nonce();
            let promise = sha256(&[&public, &own]);
            let answer = quiblo.receive(link, &[&[kind::PAIR], &promise[..], name.as_bytes()].concat()).answer.unwrap();
            assert_eq!(answer[0], kind::ANSWER);
            let (theirs, their_nonce) = answer[1..].split_at(PUBLIC_KEY_BYTES);
            assert_eq!(quiblo.receive(link, &[&[kind::REVEAL], &public[..], &own].concat()), Reply::default());
            let peer = UnparsedPublicKey::new(&ECDH_P256, theirs);
            let key = agreement::agree_ephemeral(secret, &peer, |it| pair_key(it, &own, their_nonce)).unwrap();
            self.key = Some(key);
            number_of(&public, theirs, &own, their_nonce)
        }

        fn open(&mut self, quiblo: &mut Receiver, link: &str) {
            let key = self.key.unwrap();
            let id = KnownPhone { name: String::new(), key }.id();
            let own = nonce();
            let answer = quiblo.receive(link, &[&[kind::OPEN], &id[..], &own].concat()).answer.unwrap();
            assert_eq!(answer[0], kind::OPENED);
            let (theirs, name) = answer[1..].split_at(NONCE_BYTES);
            let salt = [&own[..], theirs].concat();
            assert_eq!(Seal::new(derive(&key, &salt, "to phone")).open(name).unwrap(), "الصالة".as_bytes());
            self.to_quiblo = Some(Seal::new(derive(&key, &salt, "to Quiblo")));
            assert_eq!(self.say(quiblo, link, &[0]), Reply::default());
        }

        fn say(&mut self, quiblo: &mut Receiver, link: &str, press: &[u8]) -> Reply {
            let sealed = self.to_quiblo.as_mut().unwrap().close(press);
            quiblo.receive(link, &[&[kind::SEALED], &sealed[..]].concat())
        }
    }

    fn phone() -> Phone {
        Phone { key: None, to_quiblo: None }
    }

    fn quiblo(phones: Vec<KnownPhone>) -> (Receiver, Arc<Mutex<Vec<RemoteEvent>>>) {
        let events = Arc::new(Mutex::new(Vec::new()));
        let heard = Arc::clone(&events);
        let mut quiblo = Receiver::new([5; 8], "الصالة", phones, move |event| heard.lock().unwrap().push(event));
        quiblo.wait_for_new(true);
        (quiblo, events)
    }

    fn state(connected: &[&str], question: Option<(&str, &str)>) -> RemoteEvent {
        RemoteEvent::State {
            question: question.map(|(phone, number)| Question { phone: phone.into(), number: number.into() }),
            connected: connected.iter().map(ToString::to_string).collect(),
        }
    }

    fn hex(bytes: &[u8]) -> String {
        bytes.iter().map(|byte| format!("{byte:02x}")).collect()
    }

    /// `RemoteVectorsTest.kt` has the same numbers. When one of these has to change, phones that are out there stop
    /// being the remote.
    #[test]
    fn keys_numbers_and_seals_are_the_same_on_both_sides() {
        let phone_nonce: [u8; 16] = std::array::from_fn(|i| i as u8);
        let quiblo_nonce: [u8; 16] = std::array::from_fn(|i| i as u8 + 100);
        let key = std::array::from_fn(|i| i as u8 + 7);
        let salt = [phone_nonce, quiblo_nonce].concat();

        assert_eq!(hex(&KnownPhone { name: String::new(), key }.id()), "94107ae12b1d8ddc");
        assert_eq!(number_of(&[1; 65], &[2; 65], &phone_nonce, &quiblo_nonce), "947498");
        let mut to_phone = Seal::new(derive(&key, &salt, "to phone"));
        assert_eq!(
            hex(&to_phone.close("تلفزيون".as_bytes())),
            "466eb59fbd28ea209152756c79df79ab0df89d4490e686219126c57db0d7"
        );
        let mut to_quiblo = Seal::new(derive(&key, &salt, "to Quiblo"));
        assert_eq!(hex(&to_quiblo.close(&[0])), "056aa438d8d56b6d8753cc3a1b6eb932d3");
        assert_eq!(hex(&to_quiblo.close(&[1, 14, 2])), "204e116d4285651d07776922396406ef1bc7ae");
        assert_eq!(
            hex(&to_quiblo.close(&[&[2], "سلام".as_bytes()].concat())),
            "e65256e1589dc42c4ab75246bc223858dfc975f5ee999219a2"
        );
        let secret: [u8; 32] = std::array::from_fn(|i| i as u8 * 3);
        assert_eq!(
            hex(&pair_key(&secret, &phone_nonce, &quiblo_nonce)),
            "8263b733140cf2ddda9695b3990179de98951db094a26b837147ac33d017511d"
        );
    }

    #[test]
    fn a_new_phone_is_let_in_by_its_number_and_a_known_one_without() {
        let (mut quiblo, events) = quiblo(Vec::new());
        let mut phone = phone();
        let card = quiblo.receive("a", &[kind::HELLO, VERSION]).answer.unwrap();
        assert_eq!(card, [&[kind::QUIBLO, 1, 5, 5, 5, 5, 5, 5, 5, 5, 0x0f, 0xff], "الصالة".as_bytes()].concat());

        let number = phone.pair(&mut quiblo, "a", " هاتف ");
        assert_eq!(*events.lock().unwrap(), [state(&[], Some(("هاتف", &number)))]);
        let (link, yes, known) = quiblo.accept().unwrap();
        assert_eq!((link.as_str(), &yes[..], known.key), ("a", &[kind::YES][..], phone.key.unwrap()));
        phone.open(&mut quiblo, "a");
        assert_eq!(*events.lock().unwrap().last().unwrap(), state(&["هاتف"], None));

        // The next day.
        let (mut quiblo, events) = self::quiblo(vec![known]);
        quiblo.wait_for_new(false);
        assert!(quiblo.is_wanted());
        phone.open(&mut quiblo, "b");
        phone.say(&mut quiblo, "b", &[1, 4, 0]);
        phone.say(&mut quiblo, "b", &[1, 4, 0]);
        phone.say(&mut quiblo, "b", &[1, 4, 1]);
        phone.say(&mut quiblo, "b", &[1, 0, 2]);
        phone.say(&mut quiblo, "b", &[1, 14, 0]);
        phone.say(&mut quiblo, "b", &[9]);
        phone.say(&mut quiblo, "b", &[&[2], "مسلسل".as_bytes()].concat());
        quiblo.gone("b");
        let ok = |state| RemoteEvent::Key { key: "ok", state };
        assert_eq!(
            *events.lock().unwrap(),
            [
                state(&["هاتف"], None),
                ok(KeyState::Down),
                ok(KeyState::Repeat),
                RemoteEvent::Text { text: "مسلسل".into() },
                ok(KeyState::Up),
                state(&[], None),
            ]
        );
    }

    #[test]
    fn nobody_new_comes_in_unasked() {
        let (mut quiblo, events) = quiblo(Vec::new());
        quiblo.wait_for_new(false);
        assert!(!quiblo.is_wanted());
        let closed = Reply { answer: Some(vec![kind::CLOSED]), is_over: true };
        assert_eq!(quiblo.receive("a", &[&[kind::PAIR], &[0; 32][..]].concat()), closed);
        assert_eq!(quiblo.receive("a", &[&[kind::OPEN], &[0; 24][..]].concat()).answer, Some(vec![kind::UNKNOWN]));

        // One question at a time.
        quiblo.wait_for_new(true);
        phone().pair(&mut quiblo, "a", "a");
        assert_eq!(quiblo.receive("b", &[&[kind::PAIR], &[0; 32][..]].concat()), closed);
        assert_eq!(quiblo.refuse(), Some(("a".into(), vec![kind::NO])));
        assert!(quiblo.accept().is_none());
        phone().pair(&mut quiblo, "b", "b");
        quiblo.keep_only(&["b".into()]);
        assert_ne!(*events.lock().unwrap().last().unwrap(), state(&[], None));
        quiblo.keep_only(&["a".into()]);
        assert_eq!(*events.lock().unwrap().last().unwrap(), state(&[], None));
        assert!(quiblo.accept().is_none());
    }

    #[test]
    fn what_was_said_twice_or_makes_no_sense_ends_it() {
        let (mut quiblo, _) = quiblo(Vec::new());
        let mut phone = phone();
        phone.pair(&mut quiblo, "a", "a");
        let (_, _, known) = quiblo.accept().unwrap();
        phone.open(&mut quiblo, "a");
        let press = [&[kind::SEALED], &phone.to_quiblo.as_mut().unwrap().close(&[1, 0, 0])[..]].concat();
        assert!(!quiblo.receive("a", &press).is_over);
        assert!(quiblo.receive("a", &press).is_over);

        for message in [&[][..], &[0], &[99], &[kind::REVEAL], &[kind::SEALED, 1], &[kind::PAIR, 1], &[1; 158]] {
            assert!(quiblo.receive("b", message).is_over, "{message:?}");
        }
        // A key that is not the one that was promised, and one that is no key.
        phone.pair(&mut quiblo, "c", "c");
        quiblo.refuse();
        for promise in [[0; 32], sha256(&[&[4; 65], &[0; 16]])] {
            quiblo.receive("c", &[&[kind::PAIR], &promise[..]].concat());
            assert!(quiblo.receive("c", &[&[kind::REVEAL], &[4; 65][..], &[0; 16]].concat()).is_over);
        }

        phone.key = Some(known.key);
        phone.open(&mut quiblo, "d");
        assert_eq!(quiblo.forget(&known.key), [("d".to_owned(), vec![kind::BYE])]);
        assert!(!quiblo.phones.iter().any(|it| it.key == known.key));
        assert!(!format!("{known:?}").contains(&known.key[0].to_string()));
    }

    #[test]
    fn a_name_is_cut_between_letters() {
        assert_eq!(fitting("a🎬b", 4), "a");
        assert_eq!(fitting("a🎬b", 5), "a🎬");
    }
}
