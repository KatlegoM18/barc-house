"""
Update the vacant rooms on the Barc House website in one go.

Edit the two lists below (room number and monthly rent), then run, from the
"barc-house site" folder:

    python update_rooms.py

It rebuilds, in BOTH BarcHouseWebsite and netlify-upload:
  - the room cards on IreneRooms.html / KarooRooms.html and irene.html / karoo.html
  - the "N rooms available" badges on the home page and the rooms-page intros
  - the "from" price (home page cards, house pages, link-preview text)
  - the room list on the application form

Photos are found automatically: images/irene/iroom<N>a.jpg, b, c, d (Irene)
and images/karoo/k-room<N>a.jpg, b, c, d (Karoo), each with a copy in thumbs/.
Up to 4 per room; "a" is the main photo.
A room without photos shows "Photos coming soon".

To mark a room as reserved, add "reserved" after its rent, e.g. (6, 5570, "reserved").
A reserved room stays on the page with a "Reserved" label instead of "Available",
has no Apply button (the WhatsApp "Ask" button stays), is left off the
application form, and is not counted in "rooms available" or the "from" price.
"""
import pathlib
import re

IRENE = [  # room, monthly rent (Donna, 30 November 2026; 2027 rates)
    (3, 6470), (4, 5830), (5, 5830), (6, 5300), (7, 7420),
    (8, 7000), (10, 6100), (11, 5300), (12, 5300), (13, 5300), (21, 5410),  # 11, 13 added 5 Dec 2026
]
KAROO = [
    (1, 7000), (2, 7000), (3, 6650), (7, 7210), (9, 5570), (10, 5570), (16, 6470), (18, 7000),  # 20 Dec 2026: 5, 6, 17 taken; 10 added; 22 Dec: 16 added
]

HOUSES = {
    "Irene": {"rooms": IRENE, "folder": "irene", "prefix": "iroom", "page": "irene.html", "rooms_page": "IreneRooms.html"},
    "Karoo": {"rooms": KAROO, "folder": "karoo", "prefix": "k-room", "page": "karoo.html", "rooms_page": "KarooRooms.html"},
}
WHATSAPP = "27834432592"
I = "                "  # card indent inside the room grid


def rand(amount):
    return "R{:,}".format(amount).replace(",", " ")


def photos(root, house, n):
    h = HOUSES[house]
    found = []
    for letter in "abcd":  # up to 4 photos: 1 main + 3 thumbnails
        name = f"{h['prefix']}{n}{letter}.jpg"
        if (root / "images" / h["folder"] / name).exists() and (root / "images" / h["folder"] / "thumbs" / name).exists():
            found.append(name)
    return found


def pill(reserved):
    return ('<span class="status-pill is-reserved">Reserved</span>' if reserved
            else '<span class="status-pill">Available</span>')


def reserved_note():
    return '<span class="btn btn-sm btn-reserved" aria-disabled="true"><i class="fa-solid fa-lock"></i> Reserved</span>'


def full_card(root, house, n, price, reserved=False):
    h, pics = HOUSES[house], photos(root, house, n)
    cap = f"{house} · Room {n}"
    if pics:
        media = (f'{I}    <button type="button" class="room-media" data-lightbox="room{n}" data-src="../images/{h["folder"]}/{pics[0]}" data-caption="{cap}" aria-label="View photos of Room {n}">\n'
                 f'{I}        <img decoding="async" src="../images/{h["folder"]}/thumbs/{pics[0]}" alt="">\n'
                 f'{I}        {pill(reserved)}\n'
                 f'{I}        <span class="photo-count"><i class="fa-regular fa-images"></i> {len(pics)}</span>\n'
                 f'{I}    </button>\n')
        if len(pics) > 1:
            media += f'{I}    <div class="thumb-row">\n'
            for i, pic in enumerate(pics[1:], start=2):
                media += (f'{I}        <button type="button" data-lightbox="room{n}" data-src="../images/{h["folder"]}/{pic}" data-caption="{cap}" aria-label="Photo {i} of Room {n}">\n'
                          f'{I}            <img decoding="async" src="../images/{h["folder"]}/thumbs/{pic}" alt="">\n'
                          f'{I}        </button>\n')
            media += f'{I}    </div>\n'
    else:
        media = (f'{I}    <div class="room-media no-photos">\n'
                 f'{I}        {pill(reserved)}\n'
                 f'{I}        <i class="fa-regular fa-image" aria-hidden="true"></i>\n'
                 f'{I}        <span class="no-photos-text">Photos coming soon</span>\n'
                 f'{I}    </div>\n')
    apply = (f'{I}            {reserved_note()}\n' if reserved else
             f'{I}            <a href="application.html?room={house.lower()}-{n}" class="btn btn-primary btn-sm">Apply for Room {n}</a>\n')
    return (f'{I}<article class="room-card reveal{" is-reserved" if reserved else ""}" id="room-{n}">\n' + media +
            f'{I}    <div class="room-body">\n'
            f'{I}        <div class="room-top">\n'
            f'{I}            <h3>Room {n}</h3>\n'
            f'{I}            <p class="room-price">{rand(price)} <span>/ month</span></p>\n'
            f'{I}        </div>\n'
            f'{I}        <p>A comfortable, private space designed for student living, studying and relaxing.</p>\n'
            f'{I}        <ul class="meta-list">\n'
            f'{I}            <li><i class="fa-solid fa-door-closed"></i> Private room</li>\n'
            f'{I}            <li><i class="fa-solid fa-chair"></i> Furnished</li>\n'
            f'{I}            <li><i class="fa-solid fa-bolt"></i> Utilities included</li>\n'
            f'{I}        </ul>\n'
            f'{I}        <div class="room-actions">\n' + apply +
            f'{I}            <a href="https://wa.me/{WHATSAPP}?text=Hi,%20I%20would%20like%20to%20ask%20about%20{house}%20Room%20{n}." target="_blank" rel="noopener noreferrer" class="btn btn-outline btn-sm">\n'
            f'{I}                <i class="fa-brands fa-whatsapp"></i> Ask\n'
            f'{I}            </a>\n'
            f'{I}        </div>\n'
            f'{I}    </div>\n'
            f'{I}</article>\n')


def short_card(root, house, n, price, reserved=False):
    h, pics = HOUSES[house], photos(root, house, n)
    cap = f"{house} · Room {n}"
    tag = f'{I}        {pill(True)}\n' if reserved else ""
    if pics:
        media = (f'{I}    <button type="button" class="room-media" data-lightbox="room{n}" data-src="../images/{h["folder"]}/{pics[0]}" data-caption="{cap}" aria-label="View photos of Room {n}">\n'
                 f'{I}        <img decoding="async" src="../images/{h["folder"]}/thumbs/{pics[0]}" alt="" loading="lazy">\n' + tag +
                 f'{I}        <span class="photo-count"><i class="fa-regular fa-images"></i> {len(pics)}</span>\n'
                 f'{I}    </button>\n')
        for pic in pics[1:]:
            media += f'{I}    <span hidden data-lightbox="room{n}" data-src="../images/{h["folder"]}/{pic}" data-caption="{cap}"></span>\n'
    else:
        media = (f'{I}    <div class="room-media no-photos">\n' + tag +
                 f'{I}        <i class="fa-regular fa-image" aria-hidden="true"></i>\n'
                 f'{I}        <span class="no-photos-text">Photos coming soon</span>\n'
                 f'{I}    </div>\n')
    apply = (f'{I}            {reserved_note()}\n' if reserved else
             f'{I}            <a href="application.html?room={house.lower()}-{n}" class="btn btn-outline btn-sm">Apply for this room</a>\n')
    return (f'{I}<article class="room-card reveal{" is-reserved" if reserved else ""}">\n' + media +
            f'{I}    <div class="room-body">\n'
            f'{I}        <div class="room-top">\n'
            f'{I}            <h3>Room {n}</h3>\n'
            f'{I}            <p class="room-price">{rand(price)} <span>/ month</span></p>\n'
            f'{I}        </div>\n'
            f'{I}        <ul class="meta-list">\n'
            f'{I}            <li>Private room</li>\n'
            f'{I}            <li>Furnished</li>\n'
            f'{I}        </ul>\n'
            f'{I}        <div class="room-actions">\n' + apply +
            f'{I}        </div>\n'
            f'{I}    </div>\n'
            f'{I}</article>\n')


def replace_grid(t, grid_open, cards, after=0):
    start = t.index(grid_open, after) + len(grid_open)
    end = t.index("            </div>\n\n        </div>\n    </section>", start)
    return t[:start] + "\n" + "\n".join(cards) + "\n" + t[end:]


def count_words(n):
    return f"{n} room{'s' if n != 1 else ''} available"


def run(root):
    pages = root / "pages"
    for house, h in HOUSES.items():
        # (room, rent) or (room, rent, "reserved")
        rooms = sorted((r[0], r[1], len(r) > 2 and r[2] == "reserved") for r in h["rooms"])
        open_rooms = [(n, pr) for n, pr, res in rooms if not res] or [(n, pr) for n, pr, _ in rooms]
        low = rand(min(pr for _, pr in open_rooms))
        n_open = sum(1 for *_, res in rooms if not res)

        # Rooms page
        p = pages / h["rooms_page"]
        t = p.read_text(encoding="utf-8")
        t = replace_grid(t, '            <div class="room-grid wide">\n', [full_card(root, house, n, pr, res) for n, pr, res in rooms])
        t, k = re.subn(r"\d+ private, furnished rooms? (?:are|is) currently available",
                       f"{n_open} private, furnished room{'s are' if n_open != 1 else ' is'} currently available", t)
        assert k == 1, f"{p.name}: intro count"
        p.write_text(t, encoding="utf-8", newline="")

        # House page
        p = pages / h["page"]
        t = p.read_text(encoding="utf-8")
        t = replace_grid(t, '            <div class="room-grid">\n', [short_card(root, house, n, pr, res) for n, pr, res in rooms],
                         after=t.index('id="rooms"'))
        t, k1 = re.subn(r"Rooms from R[\d ]+ per month\.", f"Rooms from {low} per month.", t)
        t, k2 = re.subn(r"<strong>From R[\d ]+ / month</strong>", f"<strong>From {low} / month</strong>", t)
        assert k1 == 2 and k2 == 1, f"{p.name}: from price"
        p.write_text(t, encoding="utf-8", newline="")

        # Home page: badge + from price on this house's card
        p = root / "index.html"
        t = p.read_text(encoding="utf-8")
        # Irene's card comes first, then Karoo's; each has its badge, then its price
        anchor = [m.start() for m in re.finditer(r'<span class="residence-badge">\d+ rooms? available</span>', t)]
        idx = 0 if house == "Irene" else 1
        s = anchor[idx]
        e = t.index("</span>", s) + len("</span>")
        t = t[:s] + f'<span class="residence-badge">{count_words(n_open)}</span>' + t[e:]
        m = re.compile(r"<strong>R[\d ]+</strong>").search(t, s)
        t = t[:m.start()] + f"<strong>{low}</strong>" + t[m.end():]
        p.write_text(t, encoding="utf-8", newline="")

        # Application form options
        p = pages / "application.html"
        t = p.read_text(encoding="utf-8")
        m = re.search(rf'( *)<option value="{house} Room [^\n]*\n(?: *<option value="{house} Room [^\n]*\n)*', t)
        assert m, f"form options {house}"
        ind = m.group(1)
        opts = "".join(f'{ind}<option value="{house} Room {n} - {rand(pr)} per month" data-residence="{house}" '
                       f'data-key="{house.lower()}-{n}">{house} Room {n} - {rand(pr)} per month</option>\n'
                       for n, pr, res in rooms if not res)
        t = t[:m.start()] + opts + t[m.end():]
        p.write_text(t, encoding="utf-8", newline="")

        no_pics = [n for n, _, _ in rooms if not photos(root, house, n)]
        reserved = [n for n, _, res in rooms if res]
        print(f"{root.name}: {house} {n_open} available, reserved: {reserved or 'none'}, from {low}; "
              f"no photos yet: {no_pics or 'none'}")


if __name__ == "__main__":
    here = pathlib.Path(__file__).resolve().parent
    for folder in ("BarcHouseWebsite", "netlify-upload"):
        run(here / folder)
