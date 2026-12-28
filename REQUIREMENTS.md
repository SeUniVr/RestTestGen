# Requirements

### Operating system
We suggest to run RestTestGen on Ubuntu. The current version of RestTestGen has been tested on Ubuntu 26.04 LTS.

### Docker
Required if you plan to launch RestTestGen via Docker. Moreover, some external components such as the NLP Rule Extractor are Docker-based, so you need Docker to launch them before starting RestTestGen.

### Java
*Not required if you are using RestTestGen in Docker.*

Make sure to have Java 25 (LTS) installed in your system. We recommend [Eclipse Temurin](https://adoptium.net/). If your Ubuntu release provides it, you can install Java 25 with the following commands.
```
sudo apt update
sudo apt install openjdk-25-jdk
```
You do not need to install Gradle: the included Gradle wrapper (`./gradlew`) downloads the right version automatically.

### Dependencies
Dependencies are automatically installed by Gradle during the first run.

### Python
RestTestGen itself does not require Python, but the provided authentication script example does. In order to make such script work, please have Python 3 installed on your machine.
```
sudo apt update
sudo apt install python3
```