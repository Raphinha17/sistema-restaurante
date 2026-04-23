import requests

session = requests.Session()
response = session.post('http://localhost:8080/login', data={'username': 'admin', 'password': 'password'})

if response.status_code == 200:
    events = session.get('http://localhost:8080/reservas/eventos')
    print("Status:", events.status_code)
    print("Response:", events.text[:500])
else:
    print("Login failed")
