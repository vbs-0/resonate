use std::io::{self, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::Arc;
use std::thread;
use std::time::Duration;

mod tone;

use tone::{Tone, LOOP_FRAMES, SAMPLE_RATE};

const MAX_HEADER_BYTES: usize = 8192;

fn wav(tone: Tone) -> Vec<u8> {
    let sample_count = LOOP_FRAMES as u32;
    let data_bytes = sample_count * 2;
    let mut wav = Vec::with_capacity((44 + data_bytes) as usize);

    wav.extend(b"RIFF");
    wav.extend((36 + data_bytes).to_le_bytes());
    wav.extend(b"WAVEfmt ");
    wav.extend(16_u32.to_le_bytes()); // PCM format chunk size
    wav.extend(1_u16.to_le_bytes()); // PCM
    wav.extend(1_u16.to_le_bytes()); // mono
    wav.extend(SAMPLE_RATE.to_le_bytes());
    wav.extend((SAMPLE_RATE * 2).to_le_bytes());
    wav.extend(2_u16.to_le_bytes()); // block alignment
    wav.extend(16_u16.to_le_bytes()); // bits per sample
    wav.extend(b"data");
    wav.extend(data_bytes.to_le_bytes());

    for sample in tone.pcm_samples() {
        wav.extend(sample.to_le_bytes());
    }
    wav
}

struct Audio {
    water: Vec<u8>,
    dust: Vec<u8>,
}

fn main() -> io::Result<()> {
    let address = std::env::var("RESONATE_ADDR").unwrap_or_else(|_| "127.0.0.1:3000".into());
    let listener = TcpListener::bind(&address)?;
    let audio = Arc::new(Audio {
        water: wav(Tone::Water),
        dust: wav(Tone::Dust),
    });
    println!("Resonate is running at http://{}", listener.local_addr()?);

    for connection in listener.incoming() {
        match connection {
            Ok(stream) => {
                let audio = Arc::clone(&audio);
                thread::spawn(move || {
                    let _ = serve(stream, &audio);
                });
            }
            Err(error) => eprintln!("Connection failed: {error}"),
        }
    }
    Ok(())
}

fn serve(mut stream: TcpStream, audio: &Audio) -> io::Result<()> {
    let timeout = Some(Duration::from_secs(3));
    stream.set_read_timeout(timeout)?;
    stream.set_write_timeout(timeout)?;

    let mut header = [0_u8; MAX_HEADER_BYTES];
    let mut length = 0;
    let request_line = loop {
        let count = stream.read(&mut header[length..])?;
        if count == 0 {
            return Ok(());
        }
        length += count;
        let request = &header[..length];
        if request.windows(4).any(|window| window == b"\r\n\r\n") {
            break std::str::from_utf8(
                request
                    .split(|&byte| byte == b'\n')
                    .next()
                    .unwrap_or_default(),
            )
            .unwrap_or_default();
        }
        if length == header.len() {
            return respond(
                &mut stream,
                "431 Request Header Fields Too Large",
                "text/plain",
                b"",
                false,
            );
        }
    };

    let mut parts = request_line.split_ascii_whitespace();
    let (Some(method), Some(path), Some("HTTP/1.0" | "HTTP/1.1"), None) =
        (parts.next(), parts.next(), parts.next(), parts.next())
    else {
        return respond(
            &mut stream,
            "400 Bad Request",
            "text/plain",
            b"Bad request",
            false,
        );
    };

    if method != "GET" && method != "HEAD" {
        return respond(
            &mut stream,
            "405 Method Not Allowed",
            "text/plain",
            b"GET or HEAD required",
            false,
        );
    }

    let path = path.split_once('?').map_or(path, |(path, _)| path);
    let (status, mime, body): (&str, &str, &[u8]) = match path {
        "/" => (
            "200 OK",
            "text/html; charset=utf-8",
            include_bytes!("../ui/index.html"),
        ),
        "/app.css" => (
            "200 OK",
            "text/css; charset=utf-8",
            include_bytes!("../ui/app.css"),
        ),
        "/app.js" => (
            "200 OK",
            "text/javascript; charset=utf-8",
            include_bytes!("../ui/app.js"),
        ),
        "/audio/water.wav" => ("200 OK", "audio/wav", &audio.water),
        "/audio/dust.wav" => ("200 OK", "audio/wav", &audio.dust),
        "/favicon.ico" => ("204 No Content", "image/x-icon", b""),
        _ => ("404 Not Found", "text/plain", b"Not found"),
    };
    respond(&mut stream, status, mime, body, method == "HEAD")
}

fn respond(
    stream: &mut TcpStream,
    status: &str,
    mime: &str,
    body: &[u8],
    head: bool,
) -> io::Result<()> {
    write!(
        stream,
        "HTTP/1.1 {status}\r\nContent-Type: {mime}\r\n\
         Connection: close\r\nX-Content-Type-Options: nosniff\r\n\
         Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'none'\r\n"
    )?;
    if status != "204 No Content" {
        write!(stream, "Content-Length: {}\r\n", body.len())?;
    }
    if status.starts_with("405") {
        stream.write_all(b"Allow: GET, HEAD\r\n")?;
    }
    stream.write_all(b"\r\n")?;
    if !head {
        stream.write_all(body)?;
    }
    Ok(())
}
