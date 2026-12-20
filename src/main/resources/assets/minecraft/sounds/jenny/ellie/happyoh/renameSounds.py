from pydub import AudioSegment
import os

path = os.getcwd()

lenght = len(path)-1
i = lenght
soundName = ""

while i > -1:

	if(path[i] != '\\'):
		soundName += path[i]
	else:
		break
	i-=1

soundName = soundName[::-1].lower()

i = 0

for file in os.listdir():

	if(file.endswith('.mp3')):

		AudioSegment.from_mp3(open(file, "rb")).export(soundName+str(i)+'.ogg', format='ogg')
		print("turned "+ file + " into " + soundName+str(i)+'.ogg')
		os.remove(file)

	elif(file.endswith('.mp4')):
		AudioSegment.from_file(file, "mp4").export(soundName+str(i)+'.ogg', format='ogg')
		print("turned "+ file + " into " + soundName+str(i)+'.ogg')
		os.remove(file)

	elif(file.endswith('.ogg')):

		os.rename(file, soundName+str(i)+'.ogg')
		print("turned "+ file + " into " + soundName+str(i)+'.ogg')

	else:
		print("skipped " + file)
		continue
	i+=1

